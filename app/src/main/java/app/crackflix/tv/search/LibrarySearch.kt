package app.crackflix.tv.search

import app.crackflix.tv.browse.RowItems
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.notice
import app.crackflix.tv.library.premiereDay
import app.crackflix.tv.library.remaining
import app.crackflix.tv.library.runtime
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.search.TopResult
import app.crackflix.tv.ui.theme.ChipTone
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber

/** Titles to pick from before anything was typed. */
fun interface SearchSuggestions {
	/** Throws an `ApiClientException` when the server cannot say. */
	suspend fun load(): SearchAnswer
}

/** Searches everything in the library. Movies and series share the first row, other kinds follow in rows of their own. */
class LibrarySearch(
	private val library: LibraryRepository,
	private val mapper: MediaMapper,
	private val art: ItemArt,
	private val text: MediaText,
	private val strings: Strings,
) : SearchSource, SearchSuggestions {
	/** @property mayBeBest the best match can be one of these. All of these rows arrive together, so it does not change afterwards. */
	private class Kind(
		val row: String,
		val title: Int,
		val request: GetItemsRequest,
		val style: RowStyle = RowStyle.Poster,
		val mayBeBest: Boolean = false,
		val card: (BaseItemDto) -> MediaCard,
	)

	private val kinds = listOf(
		Kind(Matches, R.string.crackflix_search_matches, only(BaseItemKind.MOVIE, BaseItemKind.SERIES), mayBeBest = true) { mapper.poster(it) },
		Kind("episodes", R.string.lbl_episodes, only(BaseItemKind.EPISODE), RowStyle.Landscape, mayBeBest = true, card = ::episode),
		Kind("people", R.string.lbl_people, only(BaseItemKind.PERSON), RowStyle.Cast, mayBeBest = true, card = ::plain),
		Kind("collections", R.string.lbl_collections, only(BaseItemKind.BOX_SET), mayBeBest = true, card = ::plain),
		Kind(
			"videos",
			R.string.lbl_videos,
			GetItemsRequest(
				mediaTypes = listOf(MediaType.VIDEO),
				excludeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.EPISODE, BaseItemKind.TV_CHANNEL),
			),
			RowStyle.Landscape,
		) { mapper.landscape(it).copy(playable = false) },
		Kind("playlists", R.string.lbl_playlists, only(BaseItemKind.PLAYLIST), card = ::plain),
		Kind("music", R.string.crackflix_search_music, only(BaseItemKind.MUSIC_ARTIST, BaseItemKind.MUSIC_ALBUM, BaseItemKind.AUDIO)) {
			plain(it).copy(meta = it.albumArtist?.takeIf { artist -> artist != it.name } ?: it.productionYear?.toString())
		},
		Kind("photos", R.string.photos, only(BaseItemKind.PHOTO_ALBUM, BaseItemKind.PHOTO), RowStyle.Landscape, card = ::wide),
		Kind(
			"live-tv",
			R.string.crackflix_search_live_tv,
			only(BaseItemKind.LIVE_TV_PROGRAM, BaseItemKind.LIVE_TV_CHANNEL),
			RowStyle.Landscape,
			card = ::wide,
		),
	)

	override fun start(query: String, scope: CoroutineScope, previous: RunningSearch?): RunningSearch =
		Search(query, scope, previous?.answer?.value)

	private inner class Search(private val query: String, private val scope: CoroutineScope, shown: SearchAnswer?) : RunningSearch {
		private val _answer = MutableStateFlow(SearchAnswer())
		override val answer: StateFlow<SearchAnswer> = _answer.asStateFlow()

		/** What the server said about each of the [kinds], null while it has not said anything. */
		private val results = arrayOfNulls<Result<RowItems>>(kinds.size)

		/** The best title, decided once. Of equally good ones, movies and series come first, then the order of the server counts. */
		private val best: Candidate? by lazy(LazyThreadSafetyMode.NONE) {
			kinds.zip(results)
				.filter { (kind, _) -> kind.mayBeBest }
				.flatMap { (_, result) -> result?.getOrNull()?.items.orEmpty() }
				.map { Candidate(it, matchRank(it.name.orEmpty(), query)) }
				.minByOrNull { it.rank }
		}

		/** The best match with everything the server knows about it. */
		private var details: BaseItemDto? = null
		private val growing = HashSet<String>()

		init {
			scope.launch {
				coroutineScope {
					kinds.forEachIndexed { index, kind ->
						launch {
							// One more than the row shows, because the best match is not part of it.
							val count = shown?.rows?.find { it.id == kind.row }?.run { cards.size + 1 } ?: 0
							results[index] = attempt(kind) { load(kind, 0, maxOf(count, LibraryRepository.RowLimit)) }
							publish()
						}
					}
				}
				details = best?.let { attempt { library.item(it.item.id) }.getOrNull() }
				publish(isComplete = true)
			}
		}

		override fun onRowEnd(row: String) {
			val index = kinds.indexOfFirst { it.row == row }
			val current = results.getOrNull(index)?.getOrNull() ?: return
			if (current.items.size >= current.total || !growing.add(row)) return
			scope.launch {
				attempt(kinds[index]) { load(kinds[index], current.items.size, LibraryRepository.RowLimit) }.onSuccess { next ->
					results[index] = Result.success(RowItems(current.items + next.items, next.total))
					publish(_answer.value.isComplete)
				}
				growing -= row
			}
		}

		private suspend fun load(kind: Kind, start: Int, limit: Int): RowItems {
			val page = library.items(
				kind.request.copy(
					searchTerm = query,
					recursive = true,
					startIndex = start,
					limit = limit,
					// The numbers of other sites tell titles of other sources that are here already.
					fields = ItemRepository.browseFields + ItemFields.PROVIDER_IDS,
					imageTypeLimit = 1,
					enableTotalRecordCount = true,
				),
			)
			return RowItems(page.items, page.totalRecordCount)
		}

		private fun publish(isComplete: Boolean = false) {
			val answered = results.takeWhile { it != null }.map { it!! }
			if (answered.size <= kinds.indexOfLast { it.mayBeBest }) return

			val failure = answered.firstNotNullOfOrNull { it.exceptionOrNull() }?.let(Failure::of)
			if (failure != null && answered.none { it.isSuccess }) {
				// Without a single answer yet, the rest may still work.
				if (isComplete) _answer.value = failed(failure)
				return
			}

			val items = answered.flatMap { it.getOrNull()?.items.orEmpty() } + listOfNotNull(details)
			_answer.value = SearchAnswer(
				rows = kinds.zip(answered) { kind, result -> rowOf(kind, result.getOrNull(), best?.item) }.filterNotNull(),
				best = best?.let { BestMatch(it.rank, topResult(details ?: it.item)) },
				notices = kinds.zip(answered)
					.mapNotNull { (kind, result) -> result.exceptionOrNull()?.let { kind.row to strings.notice(Failure.of(it)) } }
					.toMap(),
				targets = items.associate { it.id.toString() to SearchTarget.InLibrary(it) },
				isComplete = isComplete,
			)
		}

		private fun failed(failure: Failure): SearchAnswer {
			val notice: Notice = strings.notice(failure)
			return SearchAnswer(
				rows = listOf(MediaRow(Matches, strings[R.string.crackflix_search_matches], strings[R.string.crackflix_search_from_library])),
				notices = mapOf(Matches to notice),
				failure = failure,
				isComplete = true,
			)
		}
	}

	private class Candidate(val item: BaseItemDto, val rank: Int)

	/** Leaves out [best], which is shown above the rows. Null when nothing else was found. */
	private fun rowOf(kind: Kind, found: RowItems?, best: BaseItemDto?): MediaRow? {
		if (found == null) return MediaRow(kind.row, strings[kind.title], style = kind.style)
		val isAbove = found.items.any { it.id == best?.id }
		val cards = found.items.filter { it.id != best?.id }.distinctBy { it.id }.map(kind.card)
		if (cards.isEmpty()) return null
		val count = text.items(if (isAbove) found.total - 1 else found.total)
		return MediaRow(
			id = kind.row,
			title = strings[kind.title],
			detail = if (kind.row == Matches) dotted(strings[R.string.crackflix_search_from_library], count) else count,
			style = kind.style,
			cards = cards,
		)
	}

	private fun topResult(item: BaseItemDto): TopResult {
		val left = item.remaining
		val isFavorite = item.userData?.isFavorite == true
		val canPlay = item.type == BaseItemKind.MOVIE || item.type == BaseItemKind.SERIES || item.type == BaseItemKind.EPISODE
		val state = when {
			!canPlay -> null
			left != null -> strings[R.string.crackflix_resume]
			item.userData?.played == true -> strings[R.string.crackflix_watched]
			else -> strings[R.string.crackflix_search_in_library]
		}
		return TopResult(
			card = if (item.type == BaseItemKind.EPISODE) mapper.poster(item).copy(title = item.name.orEmpty()) else mapper.poster(item),
			caption = dotted(kindOf(item)?.let { strings[it] }, strings[R.string.crackflix_search_from_library]),
			facts = factsOf(item) + listOfNotNull(left?.let(text::timeLeft)),
			chips = mapper.scores(item) + mapper.formats(item) + listOfNotNull(state?.let(MetaChip::state)),
			overview = item.overview,
			actions = listOfNotNull(
				DetailAction(
					SearchAction.Play,
					strings[if (left != null) R.string.crackflix_resume else R.string.crackflix_play],
					CrackflixIcons.Play,
					DetailAction.Style.Primary,
					isIconFilled = true,
				).takeIf { canPlay },
				DetailAction(
					SearchAction.Details,
					strings[R.string.crackflix_details],
					CrackflixIcons.Info,
					if (canPlay) DetailAction.Style.Secondary else DetailAction.Style.Primary,
				),
				DetailAction(
					SearchAction.Favorite,
					strings[if (isFavorite) R.string.crackflix_remove_favorite else R.string.crackflix_add_favorite],
					if (isFavorite) CrackflixIcons.Heart else CrackflixIcons.Plus,
					active = ChipTone.Pink.takeIf { isFavorite },
				),
			),
		)
	}

	private fun factsOf(item: BaseItemDto): List<String> = when (item.type) {
		BaseItemKind.EPISODE -> listOfNotNull(
			item.seriesName,
			text.episode(item.parentIndexNumber, item.indexNumber, item.indexNumberEnd),
			item.runtime?.let(text::duration),
		)

		BaseItemKind.PERSON -> listOfNotNull(
			item.premiereDay?.let { strings[R.string.crackflix_born, it.year] },
			item.productionLocations?.firstOrNull { it.isNotBlank() },
		)

		else -> mapper.hero(item).facts
	}

	private fun kindOf(item: BaseItemDto): Int? = when (item.type) {
		BaseItemKind.MOVIE -> R.string.crackflix_search_movie
		BaseItemKind.SERIES -> R.string.crackflix_search_series
		BaseItemKind.EPISODE -> R.string.crackflix_search_episode
		BaseItemKind.PERSON -> R.string.crackflix_search_person
		BaseItemKind.BOX_SET -> R.string.crackflix_search_collection
		else -> null
	}

	/** An episode by its own name, since that is what was searched for. */
	private fun episode(item: BaseItemDto) = mapper.landscape(item).copy(
		title = item.name.orEmpty(),
		meta = dotted(item.seriesName, text.episode(item.parentIndexNumber, item.indexNumber, item.indexNumberEnd)),
		playable = false,
	)

	private fun plain(item: BaseItemDto) = MediaCard(item.id.toString(), item.name.orEmpty(), art = art.poster(item))

	private fun wide(item: BaseItemDto) = MediaCard(item.id.toString(), item.name.orEmpty(), art = art.landscape(item))

	override suspend fun load(): SearchAnswer {
		val items = library.items(
			only(BaseItemKind.MOVIE, BaseItemKind.SERIES).copy(
				recursive = true,
				sortBy = listOf(ItemSortBy.IS_FAVORITE_OR_LIKED, ItemSortBy.RANDOM),
				sortOrder = listOf(SortOrder.DESCENDING),
				limit = SuggestionCount,
				fields = ItemRepository.browseFields,
				imageTypeLimit = 1,
				enableTotalRecordCount = false,
			),
		).items
		return SearchAnswer(
			rows = listOf(MediaRow("suggestions", strings[R.string.crackflix_search_suggestions], cards = items.map { mapper.poster(it) }))
				.filter { it.cards.isNotEmpty() },
			targets = items.associate { it.id.toString() to SearchTarget.InLibrary(it) },
			isComplete = true,
		)
	}

	private suspend fun <T> attempt(kind: Kind? = null, block: suspend () -> T): Result<T> = try {
		Result.success(block())
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to search for ${kind?.row ?: "the details of the best match"}")
		Result.failure(error)
	}

	private companion object {
		const val Matches = "matches"
		const val SuggestionCount = 20

		fun only(vararg kinds: BaseItemKind) = GetItemsRequest(includeItemTypes = kinds.toList())
	}
}
