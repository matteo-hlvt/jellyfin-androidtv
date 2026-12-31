package app.crackflix.tv.ui.seerr.detail

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.TitleInfo

/** Everything the page of a movie or series from Seerr shows. */
@Immutable
data class SeerrTitleState(
	val breadcrumb: List<String>,
	val info: TitleInfo,
	val status: RequestStatus,
	/** Shown at the right while there is no [request]. */
	val metadata: SeerrMetadata = SeerrMetadata(),
	/** What this profile can request. Null when there is nothing left to ask for, or when it may not. */
	val menu: RequestMenu? = null,
	/** Why nothing can be requested, for a title that has no [menu]: "You've used all 5 requests this week". */
	val blockedReason: String? = null,
	/** How the request sent from [menu] is doing. */
	val submission: RequestSubmission = RequestSubmission.Idle,
	/** The request that exists for this title, by anyone. Without it there is no status button, whatever [status] says. */
	val request: RequestInfo? = null,
	/** Text of the play button: "Play", "Resume S02 E03". Null when the library has nothing to play. */
	val play: String? = null,
	/** One trailer starts right away, several open a list. */
	val trailers: List<Option> = emptyList(),
	/** Cast, more like this and recommendations. */
	val rows: List<MediaRow> = emptyList(),
)

/** Facts about a title that is not in the library. */
@Immutable
data class SeerrMetadata(
	/** Community rating out of ten. */
	val stars: String? = null,
	/** Critics' score as a percentage. */
	val critics: String? = null,
	/** "Released", "Returning series" */
	val release: String? = null,
	val network: String? = null,
	val language: String? = null,
	val nextEpisode: String? = null,
	val budget: String? = null,
	val studio: String? = null,
	val qualityProfile: String? = null,
)

/** What can be chosen for a new request. */
@Immutable
data class RequestMenu(
	/** The line under the title: year, length and genres. */
	val facts: List<String> = emptyList(),
	/** Name of the signed-in profile. Requests are always made in its name. */
	val profile: String? = null,
	val quality: RequestOption? = null,
	val rootFolder: RequestOption? = null,
	val server: RequestOption? = null,
	/** Null when Seerr cannot tell this profile that a title has landed. */
	val notify: NotifyOption? = null,
	val terms: RequestTerms? = null,
	/** Null for a movie. */
	val seasons: SeasonChoice? = null,
)

/** A setting of a request. It can be changed when there is more than one of [choices] and is a plain fact otherwise. */
@Immutable
data class RequestOption(
	/** The current choice. Null while the choices load, during which nothing can be requested. */
	val value: String?,
	/** Follows [value] where there is room: "2.4 TB free". */
	val detail: String? = null,
	val choices: List<Option> = emptyList(),
	/** Id of the current choice. */
	val selected: String? = null,
)

enum class RequestOptionKind { Quality, RootFolder, Server }

@Immutable
data class NotifyOption(
	val isOn: Boolean,
	/** Where the notification shows up. */
	val detail: String? = null,
)

/** What happens to a request once it is sent. */
@Immutable
sealed interface RequestTerms {
	data object AutoApproved : RequestTerms

	data object NeedsApproval : RequestTerms

	/** How many requests are left: "3 of 5 movies left this week". */
	data class Quota(val text: String) : RequestTerms
}

/** The seasons of a series and which of them can be asked for. */
@Immutable
data class SeasonChoice(
	val seasons: List<RequestSeason>,
	/** Seasons that are selected when the menu opens. */
	val preselected: Set<String> = emptySet(),
	/** False when the server only takes requests for everything that is missing at once. */
	val allowsPartial: Boolean = true,
	/** How many seasons the quota still allows. Null means any number. */
	val limit: Int? = null,
)

@Immutable
data class RequestSeason(
	val id: String,
	/** "Season 4", "Specials" */
	val label: String,
	val status: SeasonStatus,
	/** False when the season is in the library, already requested or otherwise not up for request. */
	val isRequestable: Boolean,
	val episodeCount: Int? = null,
)

@Immutable
sealed interface SeasonStatus {
	data object InLibrary : SeasonStatus

	/** In the library, except for [count] episodes. */
	data class Missing(val count: Int) : SeasonStatus

	/** In the library, except for an unknown number of episodes. */
	data object Partial : SeasonStatus

	data object Requested : SeasonStatus

	data object Downloading : SeasonStatus

	/** Requested, but it could not be downloaded. */
	data object Failed : SeasonStatus

	data object Unknown : SeasonStatus

	data object NotRequested : SeasonStatus

	/** Starts on [date], a short date such as "12 Sep". */
	data class Airs(val date: String) : SeasonStatus
}

/** The life of one request from the moment it is confirmed. */
@Immutable
sealed interface RequestSubmission {
	data object Idle : RequestSubmission

	data object Sending : RequestSubmission

	/** The server took too long to answer, so it is unknown whether the request arrived. The app is finding out. */
	data object Checking : RequestSubmission

	/** The check itself failed. Only another check is offered, so that nothing is requested twice. */
	data object Unverified : RequestSubmission

	/** The check found that the request never arrived. The user can send it again. */
	data object NotArrived : RequestSubmission

	/** @property message what the server said, if it is fit to show. */
	data class Failed(val reason: RequestFailure, val message: String? = null) : RequestSubmission

	/** The request exists. Closes the menu. */
	data object Submitted : RequestSubmission

	/** Somebody else is signed in now. Closes the menu without a request. */
	data object ProfileChanged : RequestSubmission
}

/** Why a request was turned down. */
enum class RequestFailure(internal val canRetry: Boolean) {
	QuotaReached(canRetry = false),
	NotAllowed(canRetry = false),
	AlreadyRequested(canRetry = false),

	/** The server refused, for a reason of its own. */
	Declined(canRetry = true),
	Offline(canRetry = true),
}

/** A request that exists in Seerr. */
@Immutable
data class RequestInfo(
	/** From the request to the title being available, in order. */
	val steps: List<RequestStep>,
	/** Whether the signed-in profile made the request. Nobody else is ever named. */
	val isOwn: Boolean = false,
	/** "2h ago" */
	val requestedAt: String? = null,
	/** The seasons it covers: "3, 4". */
	val seasons: String? = null,
	val rootFolder: String? = null,
	val qualityProfile: String? = null,
	val canCancel: Boolean = false,
	/** Where the request itself stands. It can be behind a series that is there in part. Null when that is where the title stands. */
	val status: RequestStatus? = null,
	val cancellation: Cancellation = Cancellation.Idle,
)

/** Whether a request is being cancelled. When that has worked, there is no [RequestInfo] any more. */
@Immutable
sealed interface Cancellation {
	data object Idle : Cancellation

	data object Sending : Cancellation

	/** @property message what the server said, if it is fit to show. */
	data class Failed(val message: String? = null) : Cancellation
}

/** One stage in the timeline of a request. */
@Immutable
data class RequestStep(
	val stage: Stage,
	val progress: Progress,
	/** When it happened or how long it will take: "Auto · 1h 54m ago", "14 min left · 38.4 GB". */
	val detail: String? = null,
	/** Downloaded part, 0 to 1. */
	val fraction: Float? = null,
) {
	/** [Declined] and [Failed] end a timeline. */
	enum class Stage { Requested, Approved, Downloading, Available, Declined, Failed }

	enum class Progress { Done, Current, Upcoming }
}

/** What the user can do on the page of a title from Seerr. */
@Immutable
class SeerrTitleActions(
	val onPlay: () -> Unit = {},
	/** Plays the trailer with this id. */
	val onTrailer: (String) -> Unit = {},
	val onCard: (MediaRow, MediaCard) -> Unit = { _, _ -> },
	/** Focus is close to the last card of a row. */
	val onRowEnd: (MediaRow) -> Unit = {},
	/** Loads the page again because its status is unknown. */
	val onRefresh: () -> Unit = {},
	/** Whether a dialog is open that tells by itself how a request is doing: the request menu or the status of a request. */
	val onDialog: (isOpen: Boolean) -> Unit = {},
	/** The request menu is on screen, for options that are only loaded once somebody asks for them. */
	val onMenu: () -> Unit = {},
	/** Another choice for one of the request options. */
	val onOption: (RequestOptionKind, String) -> Unit = { _, _ -> },
	val onNotify: (Boolean) -> Unit = {},
	/** Sends the request, with the ids of the seasons for a series. Reported once for each confirmation. */
	val onRequest: (seasons: Set<String>) -> Unit = {},
	/** Finds out whether an [unverified][RequestSubmission.Unverified] request arrived. */
	val onCheckRequest: () -> Unit = {},
	val onCancelRequest: () -> Unit = {},
)
