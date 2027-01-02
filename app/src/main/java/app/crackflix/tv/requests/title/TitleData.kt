package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.search.statusOf
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.ExternalRatings
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.Quota
import app.crackflix.tv.seerr.SeasonSummary
import app.crackflix.tv.seerr.SeerrAccount
import app.crackflix.tv.seerr.SeerrSettings
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.ui.seerr.detail.Cancellation
import app.crackflix.tv.ui.seerr.detail.RequestSubmission
import app.crackflix.tv.ui.seerr.detail.SeerrTitleProblem
import app.crackflix.tv.ui.seerr.detail.SeerrTitleState

/**
 * Who a page or a request menu is shown to.
 *
 * @property generation of the login. Even the same person has another one after signing in again.
 */
internal data class Viewer(val generation: Long, val profile: ProfileKey, val profileName: String, val account: SeerrAccount)

/** Changes with every login. Null while nobody is signed in. */
internal val RequestServer.generation: Long? get() = (client?.state?.value as? SeerrState.ForProfile)?.generation

/** Everything the page of a title knows so far. Null means there is no answer yet. */
internal data class TitleData(
	val key: TitleKey,
	/** Number of the own request the page was opened for, until another one is made here. */
	val request: Int? = null,
	val viewer: Viewer? = null,
	val settings: SeerrSettings? = null,
	val details: TitleDetails? = null,
	/** Whether the page has begun. Until then the details wait for what decides about its buttons. */
	val isShown: Boolean = false,
	val problem: SeerrTitleProblem? = null,
	val quota: Quota? = null,
	val ratings: ExternalRatings? = null,
	val hasTrailer: Boolean = false,
	/** The title in the library, if this profile can play it. */
	val playable: PlayableTitle? = null,
	val similar: List<SeerrTitle>? = null,
	val recommendations: List<SeerrTitle>? = null,
	/** Name of the quality profile the own request on the page asked for. */
	val requestedQuality: String? = null,
	/** Who the open request menu belongs to. Null while it is closed. */
	val asking: Viewer? = null,
	/** Null for accounts that may not choose, and until the menu is opened. */
	val services: ServiceOptions? = null,
	val submission: RequestSubmission = RequestSubmission.Idle,
	val cancellation: Cancellation = Cancellation.Idle,
) {
	val library get() = details?.library

	val status: DisplayStatus get() = library?.statusOf(key.type, hasCopy = playable != null) ?: DisplayStatus.UNKNOWN

	/** The seasons, also those that Seerr has not noticed in the library yet. */
	val seasons: List<SeasonSummary>
		get() = details?.seasons.orEmpty().map { season ->
			val files = playable?.episodes?.get(season.number)
			when {
				files == null || !season.status.isRequestable -> season
				files < (season.episodeCount ?: 0) -> season.copy(status = DisplayStatus.PARTIALLY_AVAILABLE)
				else -> season.copy(status = DisplayStatus.AVAILABLE)
			}
		}
}

/** What is on screen. */
internal sealed interface SeerrTitlePage {
	data class Loading(val breadcrumb: List<String>) : SeerrTitlePage
	data class Problem(val problem: SeerrTitleProblem, val breadcrumb: List<String>) : SeerrTitlePage
	data class Title(val state: SeerrTitleState) : SeerrTitlePage
}
