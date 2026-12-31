package org.jellyfin.androidtv.ui.playback

import android.view.Display
import androidx.annotation.OptIn
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.DecoderCounters
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime
import app.crackflix.tv.player.Playback
import app.crackflix.tv.player.PlaybackStatistics
import app.crackflix.tv.player.PlayerSession
import org.jellyfin.androidtv.data.compat.StreamInfo
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.PlayMethod
import java.util.Locale
import kotlin.math.abs

/**
 * The [PlaybackController] of the original client, as the player page of Crackflix sees it. It is in this package because the
 * controller shares its player and its options with nobody else.
 */
@OptIn(UnstableApi::class)
class ControllerPlayback(
	private val controller: PlaybackController,
	private val queue: VideoQueueManager,
	private val display: () -> Display?,
) : Playback {
	/** Gone once the controller has ended playback. */
	private val player: ExoPlayer? get() = controller.mVideoManager?.mExoPlayer
	private val speeds = VideoSpeedController(controller)

	/** The stream there has been a picture of. */
	private var started: StreamInfo? = null
	private var videoDecoder: String? = null
	private var audioDecoder: String? = null
	private var bandwidth: Long? = null

	override val item: BaseItemDto? get() = controller.currentlyPlayingItem
	override val next: BaseItemDto? get() = controller.nextItem
	override val hasPrevious: Boolean get() = controller.hasPreviousItem()
	override val source: MediaSourceInfo? get() = controller.currentStreamInfo?.mediaSource
	override val method: PlayMethod? get() = controller.currentStreamInfo?.playMethod

	override val hasStarted: Boolean get() = started != null && started === controller.currentStreamInfo

	// Idle while the controller asks the server for the same stream from another position.
	override val isStalled: Boolean get() = player?.playbackState.let { it == Player.STATE_BUFFERING || it == Player.STATE_IDLE }
	override val isPlaying: Boolean get() = controller.isPlaying
	override val isPaused: Boolean get() = controller.isPaused
	override val canSeek: Boolean get() = controller.canSeek()

	override val position: Long get() = controller.currentPosition
	override val duration: Long get() = controller.duration
	override val buffered: Long get() = player?.bufferedPosition?.coerceAtLeast(0) ?: 0

	// The controller has no options before it has asked for a stream.
	override val audioTrack: Int? get() = controller.mCurrentOptions?.let { controller.audioStreamIndex.takeIf { it >= 0 } }
	override val subtitleTrack: Int? get() = controller.subtitleStreamIndex.takeIf { it >= 0 }

	override var speed: Float
		get() = speeds.currentSpeed.speed
		set(value) {
			speeds.currentSpeed = VideoSpeedController.SpeedSteps.entries.minBy { abs(it.speed - value) }
		}

	override var zoom: ZoomMode
		get() = controller.zoomMode
		set(value) = controller.setZoom(value)

	override fun play() = controller.play(controller.currentPosition)

	override fun pause() = controller.pause()

	override fun seek(position: Long) = controller.seek(position)

	override fun skipTo(position: Long) = controller.seek(position, true)

	override fun playNext() = controller.next()

	override fun playPrevious() = controller.prev()

	override fun selectAudioTrack(index: Int) = controller.switchAudioStream(index)

	override fun selectSubtitleTrack(index: Int?) = controller.setSubtitleIndex(index ?: NoTrack)

	override fun reload(subtitles: MediaStream?) {
		if (subtitles == null) return controller.refreshStream()
		// The controller prefers tracks in the language that was picked last over the one it is told to play.
		queue.setLastPlayedSubtitleLanguageIsoCode(subtitles.language)
		controller.stop()
		controller.play(controller.currentPosition, subtitles.index)
	}

	/** To be called while the picture moves. */
	fun onProgress() {
		val player = player ?: return
		// The controller starts every stream at its beginning and moves on from there. That picture is not worth showing.
		if (player.isPlaying && abs(player.currentPosition - controller.currentPosition) < MoveTolerance) started = controller.currentStreamInfo
	}

	/** Tells [session] what the player does, and [onReleased] when the controller is done with it. */
	fun observe(session: PlayerSession, onReleased: () -> Unit) {
		val player = player ?: return
		player.addListener(object : Player.Listener {
			// The player stops by itself when another app takes the sound for good, and the controller would still count on a picture.
			override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
				if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS) controller.pause()
			}

			override fun onEvents(player: Player, events: Player.Events) {
				if (events.containsAny(Player.EVENT_TRACKS_CHANGED, Player.EVENT_PLAYBACK_PARAMETERS_CHANGED)) session.onTracksChanged()
				else session.onPlaybackChanged()
			}
		})
		player.addAnalyticsListener(object : AnalyticsListener {
			override fun onVideoDecoderInitialized(
				eventTime: EventTime,
				decoderName: String,
				initializedTimestampMs: Long,
				initializationDurationMs: Long,
			) {
				videoDecoder = decoderName
			}

			override fun onVideoDisabled(eventTime: EventTime, decoderCounters: DecoderCounters) {
				videoDecoder = null
			}

			override fun onAudioDecoderInitialized(
				eventTime: EventTime,
				decoderName: String,
				initializedTimestampMs: Long,
				initializationDurationMs: Long,
			) {
				audioDecoder = decoderName
			}

			override fun onAudioDisabled(eventTime: EventTime, decoderCounters: DecoderCounters) {
				audioDecoder = null
			}

			override fun onBandwidthEstimate(eventTime: EventTime, totalLoadTimeMs: Int, totalBytesLoaded: Long, bitrateEstimate: Long) {
				bandwidth = bitrateEstimate
			}

			override fun onPlayerReleased(eventTime: EventTime) = onReleased()
		})
	}

	override fun statistics(): PlaybackStatistics {
		val player = player
		val memory = Runtime.getRuntime()
		return PlaybackStatistics(
			videoDecoder = videoDecoder,
			audioDecoder = audioDecoder,
			displayMode = display()?.mode?.run {
				"%dx%d@%.3ffps, id=%d".format(Locale.ROOT, physicalWidth, physicalHeight, refreshRate, modeId)
			},
			bandwidth = bandwidth,
			droppedFrames = player?.videoDecoderCounters?.droppedBufferCount ?: 0,
			memoryUsed = memory.totalMemory() - memory.freeMemory(),
			memoryLimit = memory.maxMemory(),
			bufferAhead = player?.totalBufferedDuration ?: 0,
			tracks = player?.currentTracks?.groups.orEmpty().flatMap(::tracksOf),
		)
	}

	private fun tracksOf(group: Tracks.Group) = List(group.length) { index ->
		val format = group.getTrackFormat(index)
		PlaybackStatistics.Track(
			type = Util.getTrackTypeString(group.type).uppercase(Locale.ROOT),
			codec = format.codecs ?: format.sampleMimeType.orEmpty(),
			labels = listOfNotNull(
				"res=${format.width}x${format.height}".takeIf { format.width != Format.NO_VALUE && format.height != Format.NO_VALUE },
				"channels=${format.channelCount}".takeIf { format.channelCount != Format.NO_VALUE },
				format.language?.let { "lang=$it" },
			).joinToString().ifEmpty { null },
			isSelected = group.isTrackSelected(index),
		)
	}

	private companion object {
		/** What the controller calls the absence of a track. */
		const val NoTrack = -1

		/** How far apart, in milliseconds, the player and the position it was sent to may be. */
		const val MoveTolerance = 2_000L
	}
}
