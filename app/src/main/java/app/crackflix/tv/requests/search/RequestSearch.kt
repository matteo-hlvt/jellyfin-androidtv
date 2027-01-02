package app.crackflix.tv.requests.search

import app.crackflix.tv.library.Failure
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.requests.personCardId
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.requests.requestRouteOf
import app.crackflix.tv.search.BestMatch
import app.crackflix.tv.search.RunningSearch
import app.crackflix.tv.search.SearchAnswer
import app.crackflix.tv.search.SearchSource
import app.crackflix.tv.search.SearchTarget
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.ExternalRatings
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.PersonSummary
import app.crackflix.tv.seerr.SearchResult
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto

/**
 * Searches for titles and people on the request server, for the profile that is signed in.
 *
 * @param access is given for the search page of the library. There, this is an extra below what the library found: titles that it does
 * not have, without a word about anything that goes wrong.
 */
internal class RequestSearch(
	private val server: RequestServer,
	private val results: RequestResults,
	private val copies: LibraryCopies,
	private val strings: Strings,
	private val access: QuietRequestAccess? = null,
) : SearchSource {
	private val isExtra = access != null

	override fun start(query: String, scope: CoroutineScope, previous: RunningSearch?): RunningSearch =
		Search(query, scope, (previous as? Search)?.basis?.takeIf { it.login?.generation == generation })

	private val generation: Long? get() = (server.client?.state?.value as? SeerrState.ForProfile)?.generation

	/** @param previous belongs to the same login as this one. It is let go once everything it knows has been read again. */
	private inner class Search(private val query: String, private val scope: CoroutineScope, private var previous: Search?) : RunningSearch {
		private val _answer = MutableStateFlow(previous?.answer?.value?.copy(isComplete = false) ?: SearchAnswer())
		override val answer: StateFlow<SearchAnswer> = _answer.asStateFlow()

		/** The account in whose name everything here was read. */
		var login: SeerrState.Linked? = null
			private set

		/** The latest search that found something, which is what the page shows when this one failed. */
		val basis: Search? get() = if (pages > 0) this else previous

		// By number, because pages repeat titles.
		private val titles = LinkedHashMap<TitleKey, SeerrTitle>()
		private val people = LinkedHashMap<Int, PersonSummary>()
		private var pages = 0
		private var total = 0
		private var hasMore = false
		private var isLoadingMore = false

		private var best: SearchResult? = null
		private var isBestShown: Boolean = previous?.isBestShown ?: !isExtra
		private var details: BestTitle? = null
		private var ratings: ExternalRatings? = null
		private var item: BaseItemDto? = null
		private var isComplete = false
		private var isPartial = false

		init {
			scope.launch { run() }
		}

		private suspend fun run() {
			val client = server.client
			val isReady = access?.isReady() ?: server.isReady()
			val state = client?.state?.value
			if (client == null || !isReady || state !is SeerrState.Linked) return fail(problemOf(state))
			login = state
			if (isExtra) scope.launch { endWith(client, state) }

			val found = coroutineScope { (1..(previous?.pages ?: 1)).map { async { client.catalog.search(query, it) } }.awaitAll() }
			found.firstNotNullOfOrNull { it as? SeerrResult.Failure }?.let { return fail(it.failure.requestProblem) }
			found.forEach { add(checkNotNull(it.getOrNull())) }

			val first = found.first().getOrNull()?.items.orEmpty()
			best = if (isExtra) first.firstOrNull { it is SearchResult.Title && it.title.isMissing } else first.firstOrNull()
			isComplete = !isBestShown || best !is SearchResult.Title
			publish()
			if (isComplete) previous = null else complete(client)
		}

		/** What is on the page of the library must go as soon as the profile is no longer connected. */
		private suspend fun endWith(client: SeerrClient, login: SeerrState.Linked) {
			client.state.first { it !is SeerrState.ForProfile || it.generation != login.generation || it is SeerrState.NotLinked }
			this.login = null
			// Nothing was looked for, so the page asks again when it is opened the next time.
			_answer.value = SearchAnswer(isComplete = true, isPartial = true)
		}

		override fun onBestShown() {
			if (isBestShown) return
			isBestShown = true
			val client = server.client
			if (client == null || best !is SearchResult.Title) return
			isComplete = false
			publish()
			scope.launch { complete(client) }
		}

		/** Reads what a list does not say about the best title: first its details, then what others know about it. */
		private suspend fun complete(client: SeerrClient): Unit = coroutineScope {
			val login = login ?: return@coroutineScope
			val title = (best as? SearchResult.Title)?.title ?: return@coroutineScope
			val earlier = previous?.takeIf { (it.best as? SearchResult.Title)?.title?.key == title.key }
			val answer = when (title.key.type) {
				MediaType.MOVIE -> client.catalog.movie(title.key.tmdbId).map(results::best)
				MediaType.SERIES -> client.catalog.series(title.key.tmdbId).map { results.best(it, login) }
			}
			isPartial = answer is SeerrResult.Failure
			details = answer.getOrNull() ?: earlier?.details
			ratings = earlier?.ratings
			publish()
			launch {
				if (ratings == null) ratings = client.catalog.ratings(title.key).getOrNull() ?: return@launch
				publish()
			}
			item = copies.find(title.key, title.title, details?.library?.jellyfinItemId)?.takeIf { it.hasFiles }
			isComplete = true
			previous = null
			publish()
		}

		override fun onRowEnd(row: String) {
			val client = server.client
			if (client == null || !hasMore || isLoadingMore || row !in listOf(TitleRow, PeopleRow, ExtraRow)) return
			isLoadingMore = true
			scope.launch {
				val count = cardCount(row)
				var tries = 0
				// A page can hold nothing for this row, and focus does not move on until the row gets longer.
				while (hasMore && cardCount(row) == count && tries++ < MaxTries) {
					add(client.catalog.search(query, pages + 1).getOrNull() ?: break)
				}
				isLoadingMore = false
				publish()
			}
		}

		private fun cardCount(row: String) = rowsOf().find { it.id == row }?.cards?.size

		private fun add(page: Page<SearchResult>) {
			page.items.forEach { result ->
				when (result) {
					is SearchResult.Title -> titles.putIfAbsent(result.title.key, result.title)
					is SearchResult.Person -> people.putIfAbsent(result.person.tmdbId, result.person)
				}
			}
			pages++
			total = page.totalResults
			hasMore = page.hasNext && pages < MaxPages
		}

		private fun publish() {
			val login = login?.takeIf { it.generation == generation } ?: return
			val source = strings[if (isExtra) R.string.crackflix_request_search_from_seerr else R.string.crackflix_request_search_from_tmdb]
			val top = best?.let { results.top(it, source, login, details, ratings, item) }
			val targets = (titles.keys.map { it.cardId } + people.keys.map(::personCardId)).associateWith { id ->
				SearchTarget.OnPage(checkNotNull(requestRouteOf(id)), if (id == top?.card?.id) item else null)
			}
			_answer.value = SearchAnswer(
				rows = rowsOf(),
				best = top?.let { BestMatch(rank = 0, it, isLastResort = isExtra) },
				targets = targets,
				isComplete = isComplete,
				isPartial = isPartial,
			)
		}

		private fun rowsOf(): List<MediaRow> = if (isExtra) listOfNotNull(extraRow()) else listOfNotNull(titleRow(), peopleRow())

		private fun titleRow(): MediaRow? {
			val others = titles.values.filter { it.key != (best as? SearchResult.Title)?.title?.key }
			if (others.isEmpty()) return null
			// The server counts titles and people together, so only the end of the list tells how many titles there are.
			val count =
				if (hasMore) strings.quantity(R.plurals.crackflix_request_search_results, total)
				else strings.quantity(R.plurals.crackflix_request_search_titles, others.size)
			return MediaRow(
				id = TitleRow,
				title = strings[R.string.crackflix_request_search_others],
				detail = dotted(strings[R.string.crackflix_request_search_from_tmdb], count),
				cards = others.map(results::card),
			)
		}

		private fun peopleRow(): MediaRow? {
			val others = people.values.filter { it.tmdbId != (best as? SearchResult.Person)?.person?.tmdbId }
			if (others.isEmpty()) return null
			return MediaRow(PeopleRow, strings[R.string.lbl_people], style = RowStyle.Cast, cards = others.map(results::card))
		}

		private fun extraRow(): MediaRow? {
			val missing = titles.values.filter { it.isMissing }
			if (missing.isEmpty()) return null
			return MediaRow(
				id = ExtraRow,
				title = strings[R.string.crackflix_request_search_not_in_library],
				detail = strings[R.string.crackflix_request_search_from_seerr],
				cards = missing.map(results::card),
			)
		}

		private fun fail(problem: RequestProblem) {
			_answer.value = when {
				!isExtra -> SearchAnswer(failure = if (problem == RequestProblem.Offline) Failure.Offline else Failure.Server, isComplete = true)
				// Nothing of what was there before is wrong because of that.
				problem != RequestProblem.NoAccess && previous != null -> _answer.value.copy(isComplete = true, isPartial = true)
				else -> SearchAnswer(isComplete = true, isPartial = true)
			}
			if (problem == RequestProblem.Offline) access?.pause()
		}
	}

	private companion object {
		const val TitleRow = "titles"
		const val PeopleRow = "people"
		const val ExtraRow = "requests"

		/** TMDB does not deliver more, whatever the totals say. */
		const val MaxPages = 500
		const val MaxTries = 3

		/** Whether the library does not show it, but could after a request. */
		val SeerrTitle.isMissing: Boolean
			get() = !blocklisted && status !in listOf(DisplayStatus.UNKNOWN, DisplayStatus.AVAILABLE, DisplayStatus.PARTIALLY_AVAILABLE)

		/** Why a server is of no use while it is in this [state]. */
		fun problemOf(state: SeerrState?): RequestProblem =
			(state as? SeerrState.Unavailable)?.let { SeerrFailure.Access(it.problem).requestProblem } ?: RequestProblem.NoAccess

		inline fun <T, R> SeerrResult<T>.map(change: (T) -> R): SeerrResult<R> = when (this) {
			is SeerrResult.Success -> SeerrResult.Success(change(value))
			is SeerrResult.Failure -> this
		}
	}
}
