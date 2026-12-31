package app.crackflix.tv.requests.search

import app.crackflix.tv.library.remaining
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.shown
import app.crackflix.tv.search.SearchAction
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.ExternalRatings
import app.crackflix.tv.seerr.LibraryState
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.MovieDetails
import app.crackflix.tv.seerr.PersonSummary
import app.crackflix.tv.seerr.SearchResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.SeriesDetails
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.search.TopResult
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto

/** The details of a movie or series, as far as the best match shows them. */
internal class BestTitle(
	val library: LibraryState,
	/** Whether there is anything left to ask for, whoever asks. */
	val isIncomplete: Boolean,
	val facts: (ExternalRatings?) -> Reflection,
)

/** Writes what a search on the request server found the way the search pages show it. */
internal class RequestResults(private val mapper: RequestMapper, private val strings: Strings) {
	fun card(title: SeerrTitle) = mapper.card(title)

	fun card(person: PersonSummary) = mapper.card(person)

	fun best(movie: MovieDetails) = BestTitle(movie.library, movie.library.status.isRequestable) { mapper.pill(movie, it) }

	fun best(series: SeriesDetails, login: SeerrState.Linked): BestTitle {
		val seasons = series.seasons.filter { it.number > 0 || login.settings.specialsEnabled == true }
		return BestTitle(series.library, seasons.any { it.status.isRequestable }) { mapper.pill(series, it) }
	}

	/**
	 * The large card of the best match.
	 *
	 * @param source where it comes from, in the words of the page.
	 * @param item the same title in the library, if this profile can play it.
	 */
	fun top(
		result: SearchResult,
		source: String,
		login: SeerrState.Linked,
		details: BestTitle?,
		ratings: ExternalRatings?,
		item: BaseItemDto?,
	): TopResult = when (result) {
		is SearchResult.Person -> top(result.person, source)
		is SearchResult.Title -> {
			val title = result.title
			val card = mapper.card(title)
			val facts = details?.facts(ratings) ?: card.reflection
			val status = details?.library?.statusOf(title.key.type, hasCopy = item != null)?.shown ?: card.status
			TopResult(
				card = card.copy(status = status),
				caption = dotted(strings[title.kind], source),
				facts = facts?.facts.orEmpty(),
				chips = facts?.chips.orEmpty().map { if (it is MetaChip.Status && status != null) MetaChip.Status(status) else it },
				overview = facts?.overview ?: title.overview,
				actions = actions(title, details, login, item),
			)
		}
	}

	private fun top(person: PersonSummary, source: String): TopResult {
		val titles = person.knownFor.map { it.title }.distinct().take(MaxKnownFor)
		return TopResult(
			card = mapper.card(person),
			caption = dotted(strings[R.string.crackflix_search_person], source),
			overview = if (titles.isEmpty()) null else strings[R.string.crackflix_request_search_known_for, titles.joinToString(" · ")],
			actions = listOf(detailsAction(isOnly = true)),
		)
	}

	/** What can be done with a title right now. Without [details] its state is not certain enough for more than a look at it. */
	private fun actions(title: SeerrTitle, details: BestTitle?, login: SeerrState.Linked, item: BaseItemDto?): List<DetailAction> {
		val play = item?.let {
			val label = if (it.remaining != null) R.string.crackflix_resume else R.string.crackflix_play
			DetailAction(SearchAction.Play, strings[label], CrackflixIcons.Play, DetailAction.Style.Primary, isIconFilled = true)
		}
		val request = details?.takeIf { mayRequest(title, it, login, item) }?.let {
			DetailAction(
				SearchAction.Request,
				strings[if (it.library.status.isRequestable) R.string.crackflix_request_search_request else R.string.crackflix_request_search_more],
				CrackflixIcons.Plus,
				if (play == null) DetailAction.Style.Primary else DetailAction.Style.Secondary,
			)
		}
		val underway = details?.takeIf { play == null && request == null }?.let { underway(it.library.status) }
		val others = listOfNotNull(play, request, underway)
		return others + detailsAction(isOnly = others.isEmpty())
	}

	private fun mayRequest(title: SeerrTitle, details: BestTitle, login: SeerrState.Linked, item: BaseItemDto?): Boolean {
		val library = details.library
		// The server has not noticed yet that the library got it some other way.
		val isAlreadyThere = item != null && library.status.isRequestable
		return details.isIncomplete && !isAlreadyThere && !library.blocklisted && library.status != DisplayStatus.UNKNOWN &&
			login.account.permissions.mayRequest(title.key.type, is4k = false)
	}

	/** A button that only says how far a request got. */
	private fun underway(status: DisplayStatus): DetailAction? {
		val (label, icon) = when (status) {
			DisplayStatus.REQUESTED -> R.string.crackflix_request_search_requested to CrackflixIcons.Clock
			DisplayStatus.APPROVED -> R.string.crackflix_request_search_approved to CrackflixIcons.Check
			DisplayStatus.DOWNLOADING -> R.string.crackflix_request_search_downloading to CrackflixIcons.Download
			else -> return null
		}
		return DetailAction(StateAction, strings[label], icon, DetailAction.Style.Primary, enabled = false)
	}

	private fun detailsAction(isOnly: Boolean) = DetailAction(
		SearchAction.Details,
		strings[R.string.crackflix_details],
		CrackflixIcons.Info,
		if (isOnly) DetailAction.Style.Primary else DetailAction.Style.Secondary,
	)

	private val SeerrTitle.kind: Int
		get() = if (key.type == MediaType.MOVIE) R.string.crackflix_search_movie else R.string.crackflix_search_series

	private companion object {
		const val MaxKnownFor = 3
		const val StateAction = "state"
	}
}
