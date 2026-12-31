package app.crackflix.tv.requests.section

import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.requests.requestRouteOf
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.seerr.browse.RequestDetail
import app.crackflix.tv.ui.seerr.browse.RequestFilter
import app.crackflix.tv.ui.seerr.browse.RequestQuota
import kotlinx.coroutines.flow.StateFlow

/**
 * What a tab shows. The last four belong to the requests of the profile.
 *
 * @property isWaiting whether one of them is on its way, so that it changes by itself.
 */
internal data class TabContent(
	val listing: BrowseListing = BrowseListing(),
	val requestFilter: RequestFilter = RequestFilter.All,
	val requestDetails: Map<String, RequestDetail> = emptyMap(),
	val quotas: List<RequestQuota> = emptyList(),
	val isWaiting: Boolean = false,
)

/** The content of a tab, and what the user can change about it. It belongs to one login. Use it on the main thread. */
internal interface SectionList {
	val content: StateFlow<TabContent>

	/** Whether the profile can choose how many cards fit in a row. */
	val hasPosters: Boolean get() = true

	/** Whether something that was looked at could not be loaded since the last [load]. */
	val isIncomplete: Boolean

	/**
	 * Loads everything that is on screen again. What was there before stays when that does not work out.
	 *
	 * @return why it is not complete, or null when it is.
	 */
	suspend fun load(): SeerrFailure?

	/** Loads again what is on its way, at a lower price than [load]. */
	suspend fun update(): SeerrFailure? = null

	/** The page behind a card. */
	fun routeOf(card: String): Route? = requestRouteOf(card)

	fun onFocus(card: String)

	/** These cells of a grid are on screen. */
	fun onShow(range: IntRange) = Unit

	fun onRowEnd(row: String) = Unit

	/** Puts the list in another order. Returns whether it has to be loaded again. */
	fun onSort(sort: SortControl): Boolean = false

	/** Limits the list to what passes [filter]. Returns whether it has to be loaded again. */
	fun onFilter(filter: FilterControl): Boolean = false

	fun onRequestFilter(filter: RequestFilter) = Unit
}

/**
 * What a list shows that has nothing else to show. When the profile lost its access, the section explains that in place of the list, so
 * the list keeps waiting.
 */
internal fun SeerrFailure.toContent(): BrowseContent = when (requestProblem) {
	RequestProblem.Offline -> BrowseContent.Offline
	RequestProblem.NoAccess -> if (isUnusable) BrowseContent.Failed() else BrowseContent.Loading
	RequestProblem.Missing, RequestProblem.Failed -> BrowseContent.Failed()
}

/** Something else than the request server answered. One such answer does not change what the client thinks of the server. */
internal val SeerrFailure.isUnusable: Boolean
	get() = this is SeerrFailure.Access && problem !is AccessProblem.GateBlocked && requestProblem == RequestProblem.NoAccess
