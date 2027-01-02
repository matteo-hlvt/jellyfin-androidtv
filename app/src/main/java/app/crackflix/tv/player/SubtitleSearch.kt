package app.crackflix.tv.player

import app.crackflix.tv.library.LibraryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.subtitleApi
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.RemoteSubtitleInfo
import java.util.Locale
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/** Finds subtitles on the internet through the server, and adds them to the library. */
interface SubtitleSearch {
	/** Whether the profile may do this. The server refuses everybody else. */
	val isAllowed: Boolean

	/** Subtitles for [item] in the language the profile prefers. */
	suspend fun search(item: UUID): List<RemoteSubtitleInfo>

	/**
	 * Adds the subtitles with the id [subtitles] to the file [source] of [item].
	 *
	 * @return the new track, or null when the server has them but does not list them yet.
	 */
	suspend fun add(item: UUID, source: MediaSourceInfo, subtitles: String): MediaStream?
}

class JellyfinSubtitleSearch(
	private val api: ApiClient,
	private val library: LibraryRepository,
	private val users: UserRepository,
) : SubtitleSearch {
	override val isAllowed get() = users.currentUser.value?.policy?.enableSubtitleManagement == true

	override suspend fun search(item: UUID) = withContext(Dispatchers.IO) {
		val language = users.currentUser.value?.configuration?.subtitleLanguagePreference?.takeIf { it.isNotBlank() }
		api.subtitleApi.searchRemoteSubtitles(item, language ?: Locale.getDefault().isO3Language).content
	}

	override suspend fun add(item: UUID, source: MediaSourceInfo, subtitles: String): MediaStream? {
		withContext(Dispatchers.IO) { api.subtitleApi.downloadRemoteSubtitles(item, subtitles) }
		// The server saves the file at once, but looks at the folder again in its own time.
		repeat(Attempts) {
			delay(Interval)
			val updated = library.item(item).mediaSources?.find { it.id == source.id }
			if (updated != null) addedTrack(source, updated)?.let { return it }
		}
		return null
	}

	private companion object {
		const val Attempts = 10
		val Interval = 2.seconds
	}
}

/** The subtitles in [after] that were not there [before]. The numbers of tracks do not tell, because they can shift when one is added. */
internal fun addedTrack(before: MediaSourceInfo, after: MediaSourceInfo): MediaStream? {
	val known = before.subtitles.groupingBy(::looks).eachCount()
	return after.subtitles.groupBy(::looks).firstNotNullOfOrNull { (looks, tracks) ->
		tracks.lastOrNull { it.isExternal }?.takeIf { tracks.size > (known[looks] ?: 0) }
	}
}

private fun looks(track: MediaStream) =
	listOf(track.language, track.codec, track.title, track.isForced, track.isHearingImpaired, track.isExternal)

internal val MediaSourceInfo.subtitles: List<MediaStream> get() = mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
