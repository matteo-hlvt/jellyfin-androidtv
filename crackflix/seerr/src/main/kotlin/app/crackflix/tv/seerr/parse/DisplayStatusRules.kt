package app.crackflix.tv.seerr.parse

import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.RequestStatus

/** Seerr's status of a title or season in the library. */
internal enum class LibraryStatus {
	/** No record of the title at all. */
	ABSENT,

	/** Seerr's own "unknown": a record exists, but nothing was requested or found. */
	NOTHING,
	PENDING,
	PROCESSING,
	PARTIALLY_AVAILABLE,
	AVAILABLE,
	BLOCKLISTED,
	DELETED,

	/** A value this version does not know, or a record it could not read. */
	UNREADABLE,
	;

	companion object {
		fun of(code: Int?): LibraryStatus = when (code) {
			1 -> NOTHING
			2 -> PENDING
			3 -> PROCESSING
			4 -> PARTIALLY_AVAILABLE
			5 -> AVAILABLE
			6 -> BLOCKLISTED
			7 -> DELETED
			else -> UNREADABLE
		}
	}
}

internal fun requestStatusOf(code: Int?): RequestStatus = when (code) {
	1 -> RequestStatus.PENDING
	2 -> RequestStatus.APPROVED
	3 -> RequestStatus.DECLINED
	4 -> RequestStatus.FAILED
	5 -> RequestStatus.COMPLETED
	else -> RequestStatus.UNKNOWN
}

/**
 * Condenses everything known about a title or a season into one status.
 *
 * @param requests Statuses of the requests that cover it, newest first. Declined requests of other accounts must be left out: they
 * do not keep the active account from asking.
 */
internal fun displayStatus(library: LibraryStatus, requests: List<RequestStatus>, downloading: Boolean): DisplayStatus = when (library) {
	LibraryStatus.AVAILABLE -> DisplayStatus.AVAILABLE
	LibraryStatus.PARTIALLY_AVAILABLE -> DisplayStatus.PARTIALLY_AVAILABLE
	LibraryStatus.PROCESSING -> when {
		downloading -> DisplayStatus.DOWNLOADING
		requests.firstOrNull() == RequestStatus.FAILED -> DisplayStatus.FAILED
		else -> DisplayStatus.APPROVED
	}

	LibraryStatus.PENDING -> fromRequests(requests, downloading, otherwise = DisplayStatus.REQUESTED)
	LibraryStatus.ABSENT, LibraryStatus.NOTHING, LibraryStatus.DELETED ->
		fromRequests(requests, downloading, otherwise = DisplayStatus.NOT_IN_LIBRARY)

	LibraryStatus.BLOCKLISTED, LibraryStatus.UNREADABLE -> DisplayStatus.UNKNOWN
}

/**
 * How far one request has come. The title may have moved on without it, or other seasons may be there: what counts is its own answer and
 * the [seasons] it asks for.
 *
 * @param downloading whether something it asked for is on its way.
 */
internal fun requestDisplayStatus(
	request: RequestStatus,
	seasons: List<RequestStatus>,
	library: LibraryStatus,
	downloading: Boolean,
): DisplayStatus = when {
	request == RequestStatus.DECLINED -> DisplayStatus.DECLINED
	request == RequestStatus.PENDING -> DisplayStatus.REQUESTED
	request == RequestStatus.FAILED -> DisplayStatus.FAILED
	library != LibraryStatus.PARTIALLY_AVAILABLE -> displayStatus(library, listOf(request), downloading)
	request == RequestStatus.COMPLETED -> DisplayStatus.AVAILABLE
	downloading -> DisplayStatus.DOWNLOADING
	seasons.isEmpty() -> DisplayStatus.PARTIALLY_AVAILABLE
	seasons.all { it == RequestStatus.COMPLETED } -> DisplayStatus.AVAILABLE
	seasons.any { it == RequestStatus.COMPLETED } -> DisplayStatus.PARTIALLY_AVAILABLE
	else -> DisplayStatus.APPROVED
}

private fun fromRequests(requests: List<RequestStatus>, downloading: Boolean, otherwise: DisplayStatus): DisplayStatus {
	val active = requests.firstNotNullOfOrNull { status ->
		when (status) {
			RequestStatus.PENDING -> DisplayStatus.REQUESTED
			RequestStatus.APPROVED -> if (downloading) DisplayStatus.DOWNLOADING else DisplayStatus.APPROVED
			RequestStatus.FAILED -> DisplayStatus.FAILED
			RequestStatus.UNKNOWN -> DisplayStatus.UNKNOWN
			RequestStatus.DECLINED, RequestStatus.COMPLETED -> null
		}
	}
	return when {
		active != null -> active
		// Only the newest one counts: what was completed later has overtaken an old refusal.
		requests.firstOrNull() == RequestStatus.DECLINED && otherwise == DisplayStatus.NOT_IN_LIBRARY -> DisplayStatus.DECLINED
		else -> otherwise
	}
}
