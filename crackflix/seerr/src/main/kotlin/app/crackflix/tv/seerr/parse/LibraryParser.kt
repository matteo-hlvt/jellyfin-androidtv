package app.crackflix.tv.seerr.parse

import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.DownloadProgress
import app.crackflix.tv.seerr.LibraryState
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.RequestStatus
import app.crackflix.tv.seerr.RequestedSeason
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.seerr.TitleKey
import kotlin.time.Duration
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

internal fun mediaTypeOf(wire: String?): MediaType? = MediaType.entries.firstOrNull { it.wire == wire }

private class RequestRecord(val node: Node) {
	val id = node.int("id") ?: 0
	val requesterId = node.node("requestedBy")?.int("id")
	val is4k = node.bool("is4k") == true
	val status = requestStatusOf(node.int("status"))
	val seasons = node.nodes("seasons").mapNotNull { season ->
		season.int("seasonNumber")?.let { RequestedSeason(it, seasonStatus(requestStatusOf(season.int("status")))) }
	}

	/**
	 * Seasons have a status of their own, but Seerr leaves it as it was when a request is declined, finished or fails. Then only a season
	 * that was completed on its own counts more than the request.
	 */
	private fun seasonStatus(own: RequestStatus): RequestStatus = when {
		own == RequestStatus.UNKNOWN -> status
		status == RequestStatus.FAILED && own != RequestStatus.COMPLETED -> status
		status.isActive -> own
		else -> status
	}
}

/**
 * Reads the `mediaInfo` object of one title for one account.
 *
 * @param owner The object `mediaInfo` was found in. Seerr's trending list picks the record by TMDB number alone, so a series can carry
 * the record of the movie with the same number. A record of another title counts as unreadable.
 */
internal class LibraryRecord(owner: Node, private val key: TitleKey, private val accountId: Int?) {
	private val media = owner.node("mediaInfo")?.takeIf { media ->
		(media.lacks("mediaType") || media.text("mediaType") == key.type.wire) &&
			(media.lacks("tmdbId") || media.int("tmdbId") == key.tmdbId)
	}
	private val absent = owner.lacks("mediaInfo")
	private val requests = media?.nodes("requests").orEmpty().map(::RequestRecord).sortedByDescending { it.id }

	val blocklisted: Boolean get() = libraryStatus(is4k = false) == LibraryStatus.BLOCKLISTED

	fun status(is4k: Boolean): DisplayStatus =
		displayStatus(libraryStatus(is4k), relevant(is4k).map { it.status }, downloads(is4k).isNotEmpty())

	fun seasonStatus(number: Int, is4k: Boolean): DisplayStatus {
		val title = libraryStatus(is4k)
		if (title == LibraryStatus.UNREADABLE || title == LibraryStatus.BLOCKLISTED) return DisplayStatus.UNKNOWN
		val season = media?.nodes("seasons")?.firstOrNull { it.int("seasonNumber") == number }
		val library = if (season == null) LibraryStatus.ABSENT else LibraryStatus.of(season.int(statusField(is4k)))
		val statuses = relevant(is4k).mapNotNull { request -> request.seasons.firstOrNull { it.number == number }?.status }
		return displayStatus(library, statuses, downloads(is4k).any { it.season == number })
	}

	fun state(): LibraryState = LibraryState(
		status = status(is4k = false),
		status4k = status(is4k = true),
		blocklisted = blocklisted,
		downloads = downloads(is4k = false),
		downloads4k = downloads(is4k = true),
		ownRequests = requests.filter(::isOwn).map { parseRequest(it.node, key, libraryStatus(it.is4k), downloads(it.is4k)) },
		requestedByOthers = requests.any { !isOwn(it) && it.status.isActive },
		// Seerr fills this in as soon as it has a record of a title, so for one that was only requested it is the time of the request.
		addedAt = media?.instant("mediaAddedAt").takeIf { hasArrived },
		jellyfinItemId = media?.text("jellyfinMediaId") ?: media?.text("jellyfinMediaId4k"),
	)

	private val hasArrived: Boolean
		get() = listOf(libraryStatus(is4k = false), libraryStatus(is4k = true))
			.any { it == LibraryStatus.AVAILABLE || it == LibraryStatus.PARTIALLY_AVAILABLE }

	private fun isOwn(request: RequestRecord) = accountId != null && request.requesterId == accountId

	private fun relevant(is4k: Boolean) = requests.filter { it.is4k == is4k && (it.status != RequestStatus.DECLINED || isOwn(it)) }

	private fun downloads(is4k: Boolean) =
		media?.nodes(if (is4k) "downloadStatus4k" else "downloadStatus").orEmpty().map(::parseDownload)

	private fun libraryStatus(is4k: Boolean): LibraryStatus = when {
		absent -> LibraryStatus.ABSENT
		media == null -> LibraryStatus.UNREADABLE
		else -> LibraryStatus.of(media.int(statusField(is4k)))
	}

	private fun statusField(is4k: Boolean) = if (is4k) "status4k" else "status"
}

private val RequestStatus.isActive: Boolean
	get() = this == RequestStatus.PENDING || this == RequestStatus.APPROVED || this == RequestStatus.FAILED

/** The number of the account a request belongs to, or null if Seerr left it out. */
internal fun requesterOf(request: Node): Int? = request.node("requestedBy")?.int("id")

/** @return Null without an id: such a request cannot be shown, refreshed or cancelled. */
internal fun parseStandaloneRequest(node: Node): SeerrRequest? {
	if (node.int("id") == null) return null
	val media = node.node("media")
	val type = mediaTypeOf(node.text("type") ?: media?.text("mediaType"))
	val tmdbId = media?.int("tmdbId")
	val is4k = node.bool("is4k") == true
	val downloads = media?.nodes(if (is4k) "downloadStatus4k" else "downloadStatus").orEmpty().map(::parseDownload)
	val library = LibraryStatus.of(media?.int(if (is4k) "status4k" else "status"))
	return parseRequest(node, if (type != null && tmdbId != null) TitleKey(type, tmdbId) else null, library, downloads)
}

private fun parseRequest(node: Node, title: TitleKey?, library: LibraryStatus, downloads: List<DownloadProgress>): SeerrRequest {
	val record = RequestRecord(node)
	val seasons = record.seasons.map { it.number }
	val ownDownloads = downloads.filter { seasons.isEmpty() || it.season == null || it.season in seasons }
	return SeerrRequest(
		id = record.id,
		title = title,
		is4k = record.is4k,
		status = record.status,
		displayStatus = requestDisplayStatus(record.status, record.seasons.map { it.status }, library, ownDownloads.isNotEmpty()),
		requestedAt = node.instant("createdAt"),
		changedAt = node.instant("updatedAt"),
		seasons = record.seasons.sortedBy { it.number },
		serverId = node.int("serverId"),
		profileId = node.int("profileId"),
		profileName = node.text("profileName"),
		rootFolder = node.text("rootFolder"),
		downloads = ownDownloads,
	)
}

private fun parseDownload(node: Node): DownloadProgress {
	val size = node.long("size")?.takeIf { it > 0 }
	val left = node.long("sizeLeft")?.takeIf { it >= 0 }
	val episode = node.node("episode")
	return DownloadProgress(
		id = node.text("downloadId"),
		title = node.text("title"),
		status = node.text("status"),
		sizeBytes = size,
		sizeLeftBytes = left,
		progress = if (size != null && left != null) (1 - left.toDouble() / size).coerceIn(0.0, 1.0) else null,
		timeLeft = parseTimeLeft(node.text("timeLeft")),
		estimatedCompletion = node.instant("estimatedCompletionTime"),
		season = episode?.int("seasonNumber"),
		episode = episode?.int("episodeNumber"),
	)
}

private val timeLeftPattern = Regex("""(?:(\d{1,4})\.)?(\d{1,2}):(\d{2}):(\d{2})(?:\.\d+)?""")

/** Radarr and Sonarr write `hh:mm:ss`, with days and a dot in front for long downloads. */
internal fun parseTimeLeft(text: String?): Duration? {
	val (days, hours, minutes, seconds) = timeLeftPattern.matchEntire(text ?: return null)?.destructured ?: return null
	return (days.toIntOrNull() ?: 0).days + hours.toInt().hours + minutes.toInt().minutes + seconds.toInt().seconds
}
