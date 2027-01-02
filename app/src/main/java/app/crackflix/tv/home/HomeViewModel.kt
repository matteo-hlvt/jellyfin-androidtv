package app.crackflix.tv.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.library.notice
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.home.HomeState
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RowStyle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.HomeSectionType
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.UserDto
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.util.Locale
import java.util.UUID

/** What Home depends on besides the library. */
interface HomeEnvironment {
	/** The sections this profile chose for its home screen, in order. */
	val sections: List<HomeSectionType>

	/** After how many days a series that is not watched leaves "Next up". Zero means never. */
	val nextUpDays: Int

	val user: UserDto?

	/** The song or audiobook in the queue, playing or paused. */
	val nowPlaying: BaseItemDto?
}

/**
 * Loads Home. The rows follow the home screen settings the profile has on the server, with the libraries that have no place in the
 * rail at the end.
 */
class HomeViewModel(
	private val library: LibraryRepository,
	private val environment: HomeEnvironment,
	private val mapper: MediaMapper,
	private val text: MediaText,
	private val strings: Strings,
	loaders: PageLoaderFactory,
) : ViewModel() {
	private class Row(
		val id: String,
		val title: String,
		val style: RowStyle,
		val limit: Int = LibraryRepository.RowLimit,
		val card: (BaseItemDto) -> MediaCard,
		val load: suspend () -> List<BaseItemDto>,
	)

	/** The items behind the cards, and the series of the episodes among them. */
	private var items = emptyMap<String, BaseItemDto>()
	private val series = HashMap<UUID, BaseItemDto>()

	private var hasLoaded = false

	/** What the profile had chosen when the rows were loaded. */
	private var choices = currentChoices()

	private val _state = MutableStateFlow(HomeState(rows = firstRows()))
	val state: StateFlow<HomeState> = _state.asStateFlow()

	private val loader = loaders.create(viewModelScope, ::load)
	private val focused = FocusedDetails(viewModelScope) { id -> loadDetails(id)?.let { emit(it) } }

	init {
		focused.details.onEach { details -> _state.update { it.copy(details = details) } }.launchIn(viewModelScope)
	}

	fun onShow() {
		if (choices != currentChoices()) loader.invalidate()
		loader.onShow()
	}

	fun onHide() = loader.onHide()

	fun retry() {
		if (!hasLoaded) _state.value = HomeState(rows = firstRows())
		loader.reload()
	}

	fun itemOf(card: MediaCard): BaseItemDto? = items[card.id]

	/** Loads the complete details of [card] once focus rests on it. */
	fun onFocus(card: MediaCard) = focused.onFocus(card.id)

	private suspend fun loadDetails(id: String): Reflection? {
		val item = items[id]?.takeIf { it.type in DetailedKinds } ?: return null
		return mapper.hero(library.item(item.id), item.seriesId?.let { series[it] })
	}

	private fun currentChoices() = environment.sections to environment.nextUpDays

	private suspend fun load() {
		choices = currentChoices()
		val previous = _state.value.rows.associateBy { it.id }
		val views = try {
			library.views()
		} catch (error: ApiClientException) {
			return onFailure(error)
		}

		val rows = rowsFor(views)
		val results = arrayOfNulls<Result<List<BaseItemDto>>>(rows.size)
		coroutineScope {
			rows.forEachIndexed { index, row ->
				launch {
					results[index] = attempt(row)
					if (!hasLoaded) _state.update { it.copy(rows = firstResults(rows, results), notice = null) }
				}
			}
		}

		val failure = results.firstNotNullOfOrNull { it?.exceptionOrNull() }
		if (failure != null && results.none { it?.isSuccess == true }) return onFailure(failure)
		if (failure != null) loader.invalidate()

		items = items.takeIf { failure != null }.orEmpty() + results.flatMap { it?.getOrNull().orEmpty() }.associateBy { it.id.toString() }
		hasLoaded = true
		show(rows, results, previous)

		// What a series is about is not part of its episodes. Without it the hero of an episode has little to say.
		if (loadSeries()) show(rows, results, previous)
		focused.refresh()
	}

	private fun show(rows: List<Row>, results: Array<Result<List<BaseItemDto>>?>, previous: Map<String, MediaRow>) {
		val shown = rows.zip(results) { row, result ->
			result?.getOrNull()?.let { row.toMediaRow(it) } ?: previous[row.id]?.copy(isLoading = false)
		}
			.filterNotNull()
			.filter { it.cards.isNotEmpty() }
		_state.update { it.copy(rows = shown, notice = if (shown.isEmpty()) emptyNotice() else null) }
	}

	private fun onFailure(error: Throwable) {
		Timber.w(error, "Unable to load Home")
		loader.invalidate()
		// A failed refresh leaves the rows from before in place.
		if (!hasLoaded) _state.value = HomeState(notice = strings.notice(Failure.of(error)))
	}

	private suspend fun attempt(row: Row): Result<List<BaseItemDto>> = try {
		Result.success(row.load())
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to load the row ${row.id}")
		Result.failure(error)
	}

	private suspend fun loadSeries(): Boolean {
		val missing = items.values.filter { it.type == BaseItemKind.EPISODE }.mapNotNull { it.seriesId }.distinct() - series.keys
		if (missing.isEmpty()) return false
		return try {
			library.items(GetItemsRequest(ids = missing, fields = ItemRepository.browseFields)).items.associateByTo(series) { it.id }
			true
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to load the series of episodes on Home")
			false
		}
	}

	/** Fills the rows from the top down, so focus starts on the first one no matter which answer comes first. */
	private fun firstResults(rows: List<Row>, results: Array<Result<List<BaseItemDto>>?>): List<MediaRow> {
		val answered = results.takeWhile { it != null }.size
		return rows.mapIndexedNotNull { index, row ->
			if (index < answered) results[index]?.getOrNull()?.takeIf { it.isNotEmpty() }?.let { row.toMediaRow(it) } else row.placeholder()
		}
	}

	private fun Row.placeholder() = MediaRow(id, title, style = style, isLoading = true)

	private fun Row.toMediaRow(items: List<BaseItemDto>) = MediaRow(
		id = id,
		title = title,
		// A full row probably has more than it shows.
		detail = items.size.takeIf { it < limit }?.let { text.items(it).uppercase(Locale.getDefault()) },
		style = style,
		cards = items.distinctBy { it.id }.map(card),
	)

	private fun rowsFor(views: List<BaseItemDto>): List<Row> =
		environment.sections.distinct().flatMap { rowsFor(it, views) } + listOfNotNull(libraryRow(views))

	private fun rowsFor(section: HomeSectionType, views: List<BaseItemDto>): List<Row> = when (section) {
		HomeSectionType.RESUME -> listOf(
			playable("resume", R.string.crackflix_home_resume) { library.resume() },
		)

		HomeSectionType.NEXT_UP -> listOf(
			playable("next-up", R.string.crackflix_home_next_up) { library.nextUp() },
		)

		HomeSectionType.RESUME_AUDIO -> listOf(
			playable("resume-audio", R.string.crackflix_home_resume_audio) { library.resume(MediaType.AUDIO) },
		)

		HomeSectionType.LATEST_MEDIA -> views
			.filter { it.collectionType !in WithoutLatest && it.id !in environment.user?.configuration?.latestItemsExcludes.orEmpty() }
			.map { view ->
				Row("latest-${view.id}", strings[R.string.crackflix_home_latest, view.name.orEmpty()], RowStyle.Poster, card = ::poster) {
					library.latest(view.id)
				}
			}

		HomeSectionType.ACTIVE_RECORDINGS -> listOf(
			playable("recordings", R.string.crackflix_home_recordings) { library.recordings() },
		).filter { hasLiveTv }

		HomeSectionType.LIVE_TV -> listOf(
			playable("on-now", R.string.crackflix_home_on_now) { library.onNow() },
		).filter { hasLiveTv }

		// Libraries have their own row at the end. Books cannot be read here.
		HomeSectionType.LIBRARY_TILES_SMALL, HomeSectionType.LIBRARY_BUTTONS, HomeSectionType.RESUME_BOOK, HomeSectionType.NONE -> emptyList()
	}

	/** The server refuses everything about live TV to a profile that may not watch it. */
	private val hasLiveTv get() = environment.user?.policy?.enableLiveTvAccess == true

	private fun playable(id: String, title: Int, load: suspend () -> List<BaseItemDto>) =
		Row(id, strings[title], RowStyle.Landscape, card = ::landscape, load = load)

	/** Libraries the rail does not cover: it opens all movies and all shows, but not one library of several, nor music or live TV. */
	private fun libraryRow(views: List<BaseItemDto>): Row? {
		val playing = environment.nowPlaying
		val libraries = views.filter { view ->
			val hasOwnPage = view.collectionType == CollectionType.MOVIES || view.collectionType == CollectionType.TVSHOWS
			!hasOwnPage || views.count { it.collectionType == view.collectionType } > 1
		}
		if (playing == null && libraries.isEmpty()) return null
		return Row(LibraryRow, strings[R.string.crackflix_home_libraries], RowStyle.Landscape, limit = 0, card = { item ->
			if (item.id == playing?.id) mapper.landscape(item).copy(meta = strings[R.string.crackflix_home_now_playing]) else mapper.library(item)
		}) { listOfNotNull(playing) + libraries }
	}

	private fun landscape(item: BaseItemDto) = mapper.landscape(item).copy(reflection = heroOf(item))

	private fun poster(item: BaseItemDto) = mapper.poster(item).copy(reflection = heroOf(item))

	private fun heroOf(item: BaseItemDto) = mapper.hero(item, item.seriesId?.let { series[it] })

	/** What is certain to be asked for, so the page has its shape before the server has answered. */
	private fun firstRows(): List<MediaRow> = environment.sections.distinct()
		.flatMap { rowsFor(it, emptyList()) }
		.map { it.placeholder() }

	private fun emptyNotice() = Notice(
		NoticeKind.Empty,
		strings[R.string.crackflix_home_empty_title],
		strings[R.string.crackflix_home_empty_message],
		strings[R.string.crackflix_retry],
	)

	companion object {
		const val LibraryRow = "libraries"

		/** Kinds whose hero says more once the item was loaded completely. */
		private val DetailedKinds = setOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.SERIES, BaseItemKind.VIDEO)

		private val WithoutLatest = setOf(CollectionType.PLAYLISTS, CollectionType.LIVETV, CollectionType.BOXSETS, CollectionType.BOOKS)
	}
}
