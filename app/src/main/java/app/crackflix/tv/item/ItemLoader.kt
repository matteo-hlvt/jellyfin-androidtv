package app.crackflix.tv.item

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.ui.detail.DetailProblem
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/**
 * Loads everything on a detail page into its [store]. The parts are asked for together and shown as they arrive. One that fails keeps
 * what was there before.
 */
class ItemLoader(
	private val store: ItemStore,
	private val library: LibraryRepository,
	private val repository: ItemPageRepository,
	private val seasons: ItemSeasons,
	private val hasExternalTrailer: (BaseItemDto) -> Boolean,
) {
	/** Why the last load is missing something. */
	private var failure: ApiClientException? = null

	/** Whether everything the last load asked for has arrived. */
	val isComplete: Boolean get() = failure == null

	/** The series to show instead of the season the page was opened for. */
	private var seriesOfSeason: UUID? = null

	/**
	 * Loads the item [id].
	 *
	 * @param onItem receives the item before it is shown.
	 * @return the item when there is no page for it, or null.
	 */
	suspend fun load(id: UUID, onItem: () -> Unit): UUID? {
		failure = null
		try {
			seriesOfSeason?.let { return loadPage(it, BaseItemKind.SERIES, null, onItem).let { null } }
			// Most pages are opened for something of a known kind, so nothing has to wait for the item.
			val known = store.details.kind
			val first = if (known == null || known == BaseItemKind.SEASON) library.item(id) else null
			val kind = first?.type ?: known
			if (kind !in ItemPage.Kinds) return id
			if (first?.type != BaseItemKind.SEASON) {
				loadPage(id, kind, first, onItem)
				return null
			}
			val series = first.seriesId ?: return id
			seriesOfSeason = series
			seasons.startAt(first.id)
			loadPage(series, BaseItemKind.SERIES, null, onItem)
		} catch (error: ApiClientException) {
			onFailure(error)
		}
		return null
	}

	private suspend fun loadPage(id: UUID, kind: BaseItemKind?, loaded: BaseItemDto?, onItem: () -> Unit) = coroutineScope {
		store.update { it.copy(kind = kind) }
		when (kind) {
			BaseItemKind.PERSON -> launch { loadPerson(id) }
			BaseItemKind.BOX_SET -> launch { loadCollection(id) }
			BaseItemKind.EPISODE -> Unit
			else -> launch { loadSimilar(id) }
		}
		val next = if (kind == BaseItemKind.SERIES) async { part("next episode") { library.nextUp(id, limit = 1) } } else null
		val seasonList = if (kind == BaseItemKind.SERIES) async { loadSeasons(id) } else null

		val item = loaded ?: library.item(id)
		store.update { it.copy(item = item, problem = null, hasExternalTrailer = hasExternalTrailer(item)) }
		onItem()

		if (kind == BaseItemKind.MOVIE || kind == BaseItemKind.EPISODE) launch { loadFile() }
		store.details.version?.let { version -> launch { refreshVersion(version.id) } }
		if (kind == BaseItemKind.MOVIE || kind == BaseItemKind.SERIES) {
			launch { loadTrailers(item) }
			launch { loadExtras(item) }
		}
		if (kind == BaseItemKind.EPISODE) launch { loadSeries(item) }
		if (next != null) {
			val episodes = next.await()
			store.update { details ->
				val before = details.series
				details.copy(series = before.copy(isNextKnown = true, next = if (episodes == null) before.next else episodes.firstOrNull()))
			}
			seasonList?.await()?.let { seasons.refresh(it) }
		}
	}

	private fun onFailure(error: ApiClientException) {
		Timber.w(error, "Unable to load an item")
		failure = error
		val reason = Failure.of(error)
		// A failed refresh leaves the page as it is, unless the item is no longer there.
		val isShown = store.page.value !is ItemPage.Loading && store.page.value !is ItemPage.Problem
		if (isShown && reason != Failure.NotFound) return
		store.update {
			it.copy(
				problem = when (reason) {
					Failure.NotFound -> DetailProblem.Removed
					Failure.Offline -> DetailProblem.Offline
					Failure.SignedOut -> DetailProblem.SignedOut
					Failure.Server -> DetailProblem.Failed
				},
			)
		}
	}

	/** Runs [load], or returns null when it fails. */
	private suspend fun <T> part(name: String, load: suspend () -> T): T? = try {
		load()
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to load the $name")
		failure = error
		null
	}

	private suspend fun loadSimilar(id: UUID) {
		val similar = part("similar titles") { repository.similar(id) }
		store.update { it.copy(similar = similar ?: it.similar.orEmpty()) }
	}

	private suspend fun loadTrailers(item: BaseItemDto) {
		if ((item.localTrailerCount ?: 0) == 0) return store.update { it.copy(trailers = emptyList()) }
		val trailers = part("trailers") { repository.trailers(item.id) } ?: return
		store.update { it.copy(trailers = trailers) }
	}

	private suspend fun loadExtras(item: BaseItemDto) {
		val extras = if (item.hasExtras) part("extras") { repository.extras(item.id) } else emptyList()
		store.update { it.copy(extras = extras ?: it.extras.orEmpty()) }
	}

	private suspend fun loadSeasons(series: UUID): List<BaseItemDto>? = try {
		repository.seasons(series)
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to load the seasons")
		failure = error
		if (store.details.series.seasons == null) store.update { it.copy(series = it.series.copy(seasonsFailure = Failure.of(error))) }
		null
	}

	/** What is only worth knowing once the page is there: which library the file is in and whether it plays as it is. */
	suspend fun loadFile() = coroutineScope {
		val item = store.details.shown ?: return@coroutineScope
		val source = store.details.source?.id
		launch {
			val name = part("library name") { repository.libraryOf(item.id) } ?: return@launch
			store.update { it.copy(library = name) }
		}
		if (source != null && item.isAvailable && source !in store.details.playMethods) {
			val method = part("play method") { repository.playMethod(item.id, source) } ?: return@coroutineScope
			store.update { it.copy(playMethods = it.playMethods + (source to method)) }
		}
	}

	private suspend fun loadSeries(episode: BaseItemDto) = coroutineScope {
		val series = episode.seriesId ?: return@coroutineScope
		launch {
			val item = part("series") { library.item(series) } ?: return@launch
			store.update { it.copy(episode = it.episode.copy(series = item)) }
		}
		launch {
			val around = part("next episode") { repository.neighbours(series, episode.id) } ?: return@launch
			val index = around.indexOfFirst { it.id == episode.id }
			if (index < 0) return@launch
			store.update {
				it.copy(episode = it.episode.copy(previous = around.getOrNull(index - 1), next = around.getOrNull(index + 1)))
			}
		}
		val season = episode.seasonId ?: return@coroutineScope
		val episodes = part("season") { repository.episodes(series, season) } ?: return@coroutineScope
		store.update { it.copy(episode = it.episode.copy(season = episodes)) }
	}

	/** Shown all at once, so focus can start on the first title. */
	private suspend fun loadPerson(id: UUID) = coroutineScope {
		val movies = async { credits(id, BaseItemKind.MOVIE) }
		val shows = async { credits(id, BaseItemKind.SERIES) }
		val episodes = async { credits(id, BaseItemKind.EPISODE) }
		val known = part("best titles") {
			library.items(
				GetItemsRequest(
					personIds = listOf(id),
					includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
					recursive = true,
					sortBy = listOf(ItemSortBy.COMMUNITY_RATING),
					sortOrder = listOf(SortOrder.DESCENDING),
					fields = listOf(ItemFields.PEOPLE),
					enableTotalRecordCount = false,
					limit = KnownTitles,
				),
			).items
		}
		val before = store.details.person
		// "Nothing in your library" would not be true.
		if (before == null && listOf(movies, shows, episodes).awaitAll().all { it == null }) throw failure ?: return@coroutineScope
		val part = PersonPart(
			movies = movies.await() ?: before?.movies ?: Credits(),
			shows = shows.await() ?: before?.shows ?: Credits(),
			episodes = episodes.await() ?: before?.episodes ?: Credits(),
			known = known ?: before?.known.orEmpty(),
		)
		store.update { it.copy(person = part) }
	}

	private suspend fun credits(person: UUID, kind: BaseItemKind): Credits? = part("titles of a person") {
		val result = library.items(
			GetItemsRequest(
				personIds = listOf(person),
				includeItemTypes = listOf(kind),
				recursive = true,
				sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.SORT_NAME),
				sortOrder = listOf(SortOrder.DESCENDING, SortOrder.ASCENDING),
				fields = ItemRepository.browseFields + ItemFields.PROVIDER_IDS,
				imageTypeLimit = 1,
				limit = PersonTitles,
			),
		)
		Credits(result.items, result.totalRecordCount)
	}

	private suspend fun loadCollection(id: UUID) {
		val titles = part("titles of a collection") {
			library.items(
				GetItemsRequest(
					parentId = id,
					sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.SORT_NAME),
					fields = ItemRepository.browseFields,
					imageTypeLimit = 1,
				),
			).items
		}
		if (titles != null) store.update { it.copy(titles = titles) } else if (store.details.titles == null) failure?.let { throw it }
	}

	/** Loads another version of the page's item: every version is an item of its own. */
	suspend fun loadVersion(source: String): Boolean {
		val id = source.toUUIDOrNull() ?: return false
		val version = if (id == store.details.item?.id) null else part("version of a title") { library.item(id) } ?: return false
		store.update { it.copy(version = version) }
		return true
	}

	/** Unless the user picked another one meanwhile. */
	private suspend fun refreshVersion(id: UUID) {
		val version = part("version of a title") { library.item(id) } ?: return
		store.update { if (it.version?.id == id) it.copy(version = version) else it }
	}

	private companion object {
		const val PersonTitles = 100
		const val KnownTitles = 8
	}
}
