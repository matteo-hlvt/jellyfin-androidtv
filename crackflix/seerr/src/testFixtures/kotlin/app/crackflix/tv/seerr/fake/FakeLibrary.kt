package app.crackflix.tv.seerr.fake

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.temporal.ChronoUnit

internal const val REQUEST_PENDING = 1
internal const val REQUEST_APPROVED = 2
internal const val REQUEST_DECLINED = 3
internal const val REQUEST_FAILED = 4
internal const val REQUEST_COMPLETED = 5

internal const val MEDIA_NOTHING = 1
internal const val MEDIA_PENDING = 2
internal const val MEDIA_PROCESSING = 3
internal const val MEDIA_PARTIAL = 4
internal const val MEDIA_AVAILABLE = 5
internal const val MEDIA_BLOCKLISTED = 6

internal class FakeMedia(val id: Int, val type: String, val tmdbId: Int) {
	var status = MEDIA_NOTHING
	var status4k = MEDIA_NOTHING
	val seasons = sortedMapOf<Int, Int>()
	val seasons4k = sortedMapOf<Int, Int>()

	/** Progress from 0 to 1 while a download runs. */
	var download: Double? = null
	var downloadingSeason: Int? = null

	/** How many episodes the download brings. Seerr then lists it once for each of them, always with its whole size. */
	var downloadingEpisodes = 1

	/** The item in Jellyfin's library. */
	var jellyfinId: String? = null

	fun status(is4k: Boolean) = if (is4k) status4k else status
	fun seasons(is4k: Boolean) = if (is4k) seasons4k else seasons
	fun change(is4k: Boolean, value: Int) = if (is4k) status4k = value else status = value
}

internal class FakeRequest(
	val id: Int,
	val media: FakeMedia,
	val ownerId: Int,
	val is4k: Boolean,
	val seasons: List<Int>,
	val serverId: Int?,
	val profileId: Int?,
	val rootFolder: String?,
	val createdAt: Instant,
) {
	var status = REQUEST_PENDING

	/** Seasons have a status of their own, which can lag behind the one of the request. */
	var seasonStatus = REQUEST_PENDING
	var updatedAt = createdAt
}

/** The database of the fake: what is in the library and who asked for what. */
internal class FakeLibrary(
	private val catalog: FakeCatalog,
	private val now: () -> Instant,
	private val account: (Int) -> FakeAccount?,
) {
	val media = mutableListOf<FakeMedia>()
	val requests = mutableListOf<FakeRequest>()
	private var nextId = 100

	fun find(type: String, tmdbId: Int) = media.firstOrNull { it.type == type && it.tmdbId == tmdbId }

	fun obtain(type: String, tmdbId: Int) = find(type, tmdbId) ?: FakeMedia(nextId++, type, tmdbId).also(media::add)

	@Suppress("LongParameterList")
	fun add(
		media: FakeMedia,
		ownerId: Int,
		is4k: Boolean,
		seasons: List<Int>,
		approved: Boolean,
		serverId: Int? = null,
		profileId: Int? = null,
		rootFolder: String? = null,
	): FakeRequest {
		val request = FakeRequest(nextId++, media, ownerId, is4k, seasons, serverId, profileId, rootFolder, now())
		requests += request
		if (media.status(is4k) !in MEDIA_PROCESSING..MEDIA_AVAILABLE) media.change(is4k, MEDIA_PENDING)
		seasons.forEach { media.seasons(is4k)[it] = MEDIA_PENDING }
		if (approved) approve(request)
		return request
	}

	fun approve(request: FakeRequest) = change(request, REQUEST_APPROVED, MEDIA_PROCESSING)

	fun decline(request: FakeRequest) = change(request, REQUEST_DECLINED, MEDIA_NOTHING)

	/** Radarr or Sonarr did not take it. Seerr then changes the request only, and leaves its seasons as they were. */
	fun fail(request: FakeRequest) {
		val seasonStatus = request.seasonStatus
		change(request, REQUEST_FAILED, MEDIA_PROCESSING)
		request.seasonStatus = seasonStatus
	}

	fun complete(request: FakeRequest) {
		change(request, REQUEST_COMPLETED, MEDIA_AVAILABLE)
		request.media.download = null
		val all = catalog.find(request.media.type, request.media.tmdbId)?.seasons.orEmpty().filter { it.number > 0 }
		if (all.any { request.media.seasons(request.is4k)[it.number] != MEDIA_AVAILABLE }) request.media.change(request.is4k, MEDIA_PARTIAL)
	}

	private fun change(request: FakeRequest, status: Int, mediaStatus: Int) {
		request.status = status
		request.seasonStatus = status
		request.updatedAt = now()
		// Other seasons of a series stay where they are.
		val isPartial = request.seasons.isNotEmpty() && request.media.status(request.is4k) == MEDIA_PARTIAL
		if (!isPartial || mediaStatus == MEDIA_AVAILABLE) request.media.change(request.is4k, mediaStatus)
		request.seasons.forEach { request.media.seasons(request.is4k)[it] = mediaStatus }
	}

	/** @param withRequests Seerr includes them on the page of a title only. */
	fun mediaJson(media: FakeMedia, withRequests: Boolean): JsonObject = buildJsonObject {
		put("id", media.id)
		put("mediaType", media.type)
		put("tmdbId", media.tmdbId)
		put("status", media.status)
		put("status4k", media.status4k)
		put("createdAt", "2026-01-01T12:00:00.000Z")
		// Seerr's database fills this in when the record is created, whether or not anything has arrived.
		put("mediaAddedAt", "2026-01-02T12:00:00.000Z")
		put("jellyfinMediaId", media.jellyfinId)
		putJsonArray("seasons") {
			for (number in (media.seasons.keys + media.seasons4k.keys).sorted()) addJsonObject {
				put("seasonNumber", number)
				put("status", media.seasons[number] ?: MEDIA_NOTHING)
				put("status4k", media.seasons4k[number] ?: MEDIA_NOTHING)
			}
		}
		putJsonArray("downloadStatus") { 
			media.download?.let { progress -> for (episode in 1..media.downloadingEpisodes) add(download(media, progress, episode)) }
		 }
		putJsonArray("downloadStatus4k") {}
		if (withRequests) putJsonArray("requests") {
			requests.filter { it.media === media }.forEach { add(requestJson(it, withMedia = false)) }
		}
	}

	fun requestJson(request: FakeRequest, withMedia: Boolean = true, profileName: String? = null): JsonObject = buildJsonObject {
		put("id", request.id)
		put("status", request.status)
		put("type", request.media.type)
		put("is4k", request.is4k)
		put("createdAt", request.createdAt.toString())
		put("updatedAt", request.updatedAt.toString())
		put("requestedBy", account(request.ownerId)?.toJson() ?: JsonNull)
		put("modifiedBy", JsonNull)
		put("serverId", request.serverId)
		put("profileId", request.profileId)
		put("rootFolder", request.rootFolder)
		if (profileName != null) put("profileName", profileName)
		putJsonArray("seasons") {
			for (season in request.seasons) addJsonObject { put("seasonNumber", season); put("status", request.seasonStatus) }
		}
		if (withMedia) put("media", mediaJson(request.media, withRequests = false))
	}

	private fun download(media: FakeMedia, progress: Double, episode: Int) = buildJsonObject {
		val size = 8_000_000_000L
		put("mediaType", media.type)
		put("externalId", media.id)
		put("size", size)
		put("sizeLeft", (size * (1 - progress)).toLong())
		put("status", "downloading")
		put("timeLeft", "00:12:30")
		put("estimatedCompletionTime", now().plus(12, ChronoUnit.MINUTES).toString())
		put("downloadId", "download-${media.id}")
		put("title", "${catalog.find(media.type, media.tmdbId)?.name} 1080p")
		media.downloadingSeason?.let { season ->
			putJsonObject("episode") { put("seasonNumber", season); put("episodeNumber", episode); put("id", episode) }
		}
	}
}
