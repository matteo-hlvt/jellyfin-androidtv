package app.crackflix.tv.seerr

import java.time.Instant

enum class RequestStatus { UNKNOWN, PENDING, APPROVED, DECLINED, FAILED, COMPLETED }

/**
 * A request of the verified account. Requests of others never become one of these.
 *
 * @property title Null when Seerr did not say what was requested.
 * @property displayStatus Combines the request with what the library and download clients report.
 * @property profileName The quality profile. Seerr tells the name only in the list of requests.
 */
data class SeerrRequest(
	val id: Int,
	val title: TitleKey?,
	val is4k: Boolean,
	val status: RequestStatus,
	val displayStatus: DisplayStatus,
	val requestedAt: Instant?,
	val changedAt: Instant?,
	val seasons: List<RequestedSeason>,
	val serverId: Int?,
	val profileId: Int?,
	val profileName: String?,
	val rootFolder: String?,
	val downloads: List<DownloadProgress>,
) {
	/** Only a pending request can be taken back by its owner. */
	val cancellable: Boolean get() = status == RequestStatus.PENDING
}

data class RequestedSeason(val number: Int, val status: RequestStatus)

/** @property summary Null while it is not known yet, or if Seerr could not tell. */
data class TitledRequest(val request: SeerrRequest, val summary: TitleSummary?)

data class TitleSummary(val title: String, val year: Int?, val posterPath: String?)

enum class RequestFilter(internal val wire: String) {
	ALL("all"),
	PENDING("pending"),
	APPROVED("approved"),
	PROCESSING("processing"),
	UNAVAILABLE("unavailable"),
	AVAILABLE("available"),
	COMPLETED("completed"),
	FAILED("failed"),
	DELETED("deleted"),
}

/** @property is4k Whether this server is the one for 4K requests. */
data class DownloadService(val id: Int, val name: String, val is4k: Boolean, val isDefault: Boolean)

data class DownloadServiceDetails(
	val service: DownloadService,
	val defaultProfileId: Int?,
	val defaultRootFolder: String?,
	val profiles: List<QualityProfile>,
	val rootFolders: List<RootFolder>,
)

data class QualityProfile(val id: Int, val name: String)

data class RootFolder(val id: Int?, val path: String, val freeBytes: Long?, val totalBytes: Long?)
