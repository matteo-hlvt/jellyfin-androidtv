package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.RequestRefusal
import app.crackflix.tv.seerr.RequestStatus
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.seerr.detail.RequestFailure
import app.crackflix.tv.ui.seerr.detail.RequestSubmission
import org.jellyfin.androidtv.R

/**
 * How an attempt to request something ended.
 *
 * @property message replaces the usual one for its [submission]. It is told even if somebody is looking.
 * @property needsSection see [Attempt.needsSection].
 * @property isUnsent Nothing went out, because the login or the account that confirmed it was over by then.
 */
internal class Outcome(
	val submission: RequestSubmission,
	val request: SeerrRequest? = null,
	val message: String? = null,
	val needsSection: Boolean = false,
	val isUnsent: Boolean = false,
)

/** Decides how the reasons of the request server end an attempt, and finds the words for it. */
internal class OutcomeText(private val text: RequestText, private val strings: Strings) {
	fun refused(reason: RequestRefusal, type: MediaType): Outcome = when (reason) {
		RequestRefusal.ConfirmationVoid -> notSent()
		is RequestRefusal.QuotaExceeded -> failed(RequestFailure.QuotaReached, text.usedUp(reason.quota, type))
		RequestRefusal.NotPermitted, SeerrFailure.PermissionDenied -> failed(RequestFailure.NotAllowed)
		RequestRefusal.Blocklisted -> failed(RequestFailure.NotAllowed, strings[R.string.crackflix_request_title_blocklisted])
		is RequestRefusal.SeriesIncomplete -> failed(RequestFailure.Declined, strings[R.string.crackflix_request_title_incomplete])
		RequestRefusal.AlreadyRequested, RequestRefusal.NothingToRequest,
		// The sender finds out itself what became of the other request.
		RequestRefusal.AlreadyRunning, is RequestRefusal.Unresolved -> failed(RequestFailure.AlreadyRequested)

		RequestRefusal.ConfirmationUsed, RequestRefusal.No4k -> failed(RequestFailure.Declined)
		is SeerrFailure -> failed(reason)
	}

	private fun failed(failure: SeerrFailure): Outcome = when (failure.requestProblem) {
		RequestProblem.Offline -> failed(RequestFailure.Offline)
		RequestProblem.Missing -> failed(RequestFailure.Declined, strings[R.string.crackflix_request_title_unknown_title])
		RequestProblem.Failed -> failed(RequestFailure.Declined, (failure as? SeerrFailure.ServerError)?.message)
		RequestProblem.NoAccess -> when {
			failure == SeerrFailure.ProfileChanged -> notSent()
			(failure as? SeerrFailure.Access)?.problem is AccessProblem.GateBlocked -> changed(strings[R.string.crackflix_request_title_gate])
			else -> changed(strings[R.string.crackflix_request_title_not_connected])
		}
	}

	val wrongOwner: Outcome get() = changed(strings[R.string.crackflix_request_title_wrong_owner])

	/** An earlier request arrived, but for something else. */
	val earlier: Outcome get() = failed(RequestFailure.AlreadyRequested, strings[R.string.crackflix_request_title_earlier])

	fun failed(reason: RequestFailure, message: String? = null) = Outcome(RequestSubmission.Failed(reason, message))

	/** Closes the menu. With a [message] there is something to do about it in the section. */
	fun changed(message: String? = null) =
		Outcome(RequestSubmission.ProfileChanged, message = message, needsSection = message != null)

	fun notSent() = Outcome(RequestSubmission.ProfileChanged, message = notSent, isUnsent = true)

	val notSent: String get() = strings[R.string.crackflix_request_title_profile_changed]

	/** What to say about [title] once whoever confirmed it is signed in again. */
	fun signedOut(title: String): String =
		strings[R.string.crackflix_request_title_not_requested, title, strings[R.string.crackflix_request_title_failed_signed_out]]

	/** What to say about an [outcome] nobody is looking at. */
	fun describe(outcome: Outcome, title: String): String? = when (val submission = outcome.submission) {
		RequestSubmission.Submitted -> {
			val isApproved = outcome.request?.status.let { it != null && it != RequestStatus.PENDING }
			strings[if (isApproved) R.string.crackflix_request_title_approved else R.string.crackflix_request_title_requested, title]
		}

		RequestSubmission.NotArrived -> strings[R.string.crackflix_request_title_not_arrived, title]
		RequestSubmission.Unverified -> strings[R.string.crackflix_request_title_unverified, title]
		is RequestSubmission.Failed -> strings[
			R.string.crackflix_request_title_not_requested,
			title,
			submission.message ?: strings[
				when (submission.reason) {
					RequestFailure.QuotaReached -> R.string.crackflix_request_title_failed_quota
					RequestFailure.NotAllowed -> R.string.crackflix_request_title_failed_permission
					RequestFailure.AlreadyRequested -> R.string.crackflix_request_title_failed_duplicate
					RequestFailure.Declined -> R.string.crackflix_request_title_failed_other
					RequestFailure.Offline -> R.string.crackflix_request_title_failed_offline
				},
			],
		]

		else -> null
	}
}
