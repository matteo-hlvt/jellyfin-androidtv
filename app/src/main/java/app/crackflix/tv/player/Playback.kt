package app.crackflix.tv.player

import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.PlayMethod

/**
 * The player of the original client, as far as the player page needs it. It decides how something is streamed, keeps the server up to
 * date and walks through the queue. Positions and lengths are in milliseconds.
 */
interface Playback {
	/** What plays, or will as soon as it is loaded. */
	val item: BaseItemDto?

	/** What follows it in the queue. */
	val next: BaseItemDto?
	val hasPrevious: Boolean

	/** The file that plays, with its tracks. Null until the server has said how it can be streamed. */
	val source: MediaSourceInfo?
	val method: PlayMethod?

	/** Whether there is a picture. False again while the stream is opened anew. */
	val hasStarted: Boolean

	/** Whether the picture stands still until more of it arrives. */
	val isStalled: Boolean
	val isPlaying: Boolean
	val isPaused: Boolean
	val canSeek: Boolean

	val position: Long
	val duration: Long

	/** Position up to which the video is loaded. */
	val buffered: Long

	/** Index of the track that plays, or null for none. */
	val audioTrack: Int?
	val subtitleTrack: Int?

	var speed: Float
	var zoom: ZoomMode

	fun play()

	fun pause()

	/** Moves to [position] and plays on from there. Ignored while an earlier move is still under way. */
	fun seek(position: Long)

	/** The same for the end of a part that is skipped. At the end of the item this finishes it. */
	fun skipTo(position: Long)

	fun playNext()

	fun playPrevious()

	fun selectAudioTrack(index: Int)

	fun selectSubtitleTrack(index: Int?)

	/** Opens the stream again and goes on where it is now. [subtitles] is a track that was added since it was opened, to show from now on. */
	fun reload(subtitles: MediaStream? = null)

	fun statistics(): PlaybackStatistics
}

/** What the decoders and the network are doing. Null for what is not known. */
data class PlaybackStatistics(
	val videoDecoder: String? = null,
	val audioDecoder: String? = null,
	/** "3840x2160@60.000fps, id=1" */
	val displayMode: String? = null,
	/** Speed of the network as the player measured it, in bits per second. */
	val bandwidth: Long? = null,
	val droppedFrames: Int = 0,
	/** Memory the app uses and the most it may, in bytes. */
	val memoryUsed: Long = 0,
	val memoryLimit: Long = 0,
	/** How far the video is loaded beyond the position, in milliseconds. */
	val bufferAhead: Long = 0,
	val tracks: List<Track> = emptyList(),
) {
	data class Track(
		/** "VIDEO" */
		val type: String,
		/** "hvc1.2.4.L153" */
		val codec: String,
		/** "res=3840x2160" */
		val labels: String?,
		val isSelected: Boolean,
	)
}

/** The page around the player. */
interface PlayerHost {
	/** Goes back to where the player was opened from. */
	fun leave()

	/** Starts afresh with the item the queue is at. */
	fun open(position: Long = 0)

	/** Starts afresh with the item that has just finished. */
	fun openPrevious()

	/** Somebody said they are still watching. */
	fun confirmWatching()
}
