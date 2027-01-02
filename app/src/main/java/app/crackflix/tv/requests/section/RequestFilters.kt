package app.crackflix.tv.requests.section

import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.RequestStatus
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.ui.seerr.browse.RequestFilter

/**
 * Under which filter somebody looks for a request, besides all of them. A series that is there in part is something to watch, and a
 * request that got stuck after its approval is still one that was approved.
 */
internal val SeerrRequest.filter: RequestFilter?
	get() = when (displayStatus) {
		DisplayStatus.REQUESTED -> RequestFilter.Pending
		DisplayStatus.APPROVED, DisplayStatus.FAILED -> RequestFilter.Approved
		DisplayStatus.DOWNLOADING -> RequestFilter.Downloading
		DisplayStatus.PARTIALLY_AVAILABLE, DisplayStatus.AVAILABLE -> RequestFilter.Available
		DisplayStatus.DECLINED -> RequestFilter.Declined
		// Nothing is known about the title, but something about the request.
		DisplayStatus.UNKNOWN, DisplayStatus.NOT_IN_LIBRARY -> when (status) {
			RequestStatus.PENDING -> RequestFilter.Pending
			RequestStatus.APPROVED, RequestStatus.FAILED -> RequestFilter.Approved
			RequestStatus.DECLINED -> RequestFilter.Declined
			RequestStatus.COMPLETED, RequestStatus.UNKNOWN -> null
		}
	}
