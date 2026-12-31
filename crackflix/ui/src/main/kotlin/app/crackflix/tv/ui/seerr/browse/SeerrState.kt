package app.crackflix.tv.ui.seerr.browse

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.component.look
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import app.crackflix.tv.ui.seerr.link.SeerrAccessActions
import app.crackflix.tv.ui.theme.ChipTone

/** The pages of the Seerr section. */
enum class SeerrTab(@param:StringRes internal val label: Int, @param:StringRes internal val title: Int = label) {
	/** Rows of posters: trending, popular, upcoming. */
	Discover(R.string.crackflix_seerr_browse_discover),
	Movies(R.string.crackflix_seerr_browse_movies),
	Shows(R.string.crackflix_seerr_browse_shows),

	/** What the signed-in profile asked for. */
	Requests(R.string.crackflix_seerr_browse_requests, R.string.crackflix_seerr_browse_my_requests),
}

/** Everything the Seerr section shows, except its search. */
@Immutable
data class SeerrState(
	val selectedTab: SeerrTab = SeerrTab.Discover,
	/**
	 * Content of [selectedTab]. When the user switches tabs, change both at once. Discover expects rows, the other tabs items with one
	 * entry per title, null while its page has not loaded. The Requests tab names itself along the bottom edge, so its legend is not used.
	 */
	val listing: BrowseListing = BrowseListing(),
	/**
	 * Whether requests are possible. Anything but [SeerrAccess.Ready] takes the place of the tabs and their content, so keep it ready
	 * while checking again in the background.
	 */
	val access: SeerrAccess = SeerrAccess.Ready,
	/** Where the titles come from, beside the page title: "Seerr". */
	val source: String? = null,
	/** Connection state beside the page title: "Online · 2 ms". */
	val connection: ConnectionStatus? = null,
	/** What the Requests tab is limited to. */
	val requestFilter: RequestFilter = RequestFilter.All,
	/** When and for what the cards on the Requests tab were requested, by card id. */
	val requestDetails: Map<String, RequestDetail> = emptyMap(),
	/** How many requests are left. Empty when they are unlimited or the limits are unknown. */
	val quotas: List<RequestQuota> = emptyList(),
)

@Immutable
data class ConnectionStatus(val text: String, val tone: ChipTone = ChipTone.Green)

/** A choice of the user's own requests by how far they got. */
enum class RequestFilter(
	@param:StringRes internal val label: Int,
	/** Title of the notice when no request is left. */
	@param:StringRes internal val empty: Int,
	internal val icon: CrackflixIcon,
) {
	All(R.string.crackflix_seerr_browse_filter_all, R.string.crackflix_seerr_browse_no_requests_title, CrackflixIcons.List),
	Pending(
		R.string.crackflix_seerr_browse_filter_pending,
		R.string.crackflix_seerr_browse_no_pending,
		RequestStatus.Requested.look.icon,
	),
	Approved(
		R.string.crackflix_seerr_browse_filter_approved,
		R.string.crackflix_seerr_browse_no_approved,
		RequestStatus.Approved.look.icon,
	),
	Downloading(
		R.string.crackflix_seerr_browse_filter_downloading,
		R.string.crackflix_seerr_browse_no_downloading,
		RequestStatus.Downloading.look.icon,
	),
	Available(
		R.string.crackflix_seerr_browse_filter_available,
		R.string.crackflix_seerr_browse_no_available,
		RequestStatus.Available.look.icon,
	),
	Declined(
		R.string.crackflix_seerr_browse_filter_declined,
		R.string.crackflix_seerr_browse_no_declined,
		RequestStatus.Declined.look.icon,
	),
}

/** What is known about one request beyond the title it is for. */
@Immutable
data class RequestDetail(
	/** Short date in the user's language: "12 Jul". */
	val requestedOn: String? = null,
	/** Requested season numbers of a series. 0 stands for the specials. */
	val seasons: List<Int> = emptyList(),
)

/**
 * How many titles of a [type] can still be requested. For series the limit counts seasons.
 *
 * @param days after how many days a request no longer counts. Null when it always does.
 */
@Immutable
data class RequestQuota(val type: MediaType, val remaining: Int, val limit: Int, val days: Int?)

/** What the user can do in the Seerr section. */
@Immutable
class SeerrActions(
	/** Opens the search page of the section. */
	val onSearch: () -> Unit = {},
	val onSelectTab: (SeerrTab) -> Unit = {},
	/** What happens in the list of the selected tab. Opening a card opens its title, on the Requests tab too. */
	val list: BrowseActions = BrowseActions(),
	/** Reload the Requests tab with another filter and put it in the next state. */
	val onRequestFilter: (RequestFilter) -> Unit = {},
	/** What the user can do while requests are not possible. */
	val access: SeerrAccessActions = SeerrAccessActions(),
)
