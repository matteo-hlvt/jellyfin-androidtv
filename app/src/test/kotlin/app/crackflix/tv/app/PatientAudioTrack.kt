package app.crackflix.tv.app

import android.media.AudioFormat
import android.media.AudioTrack
import android.os.SystemClock
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadow.api.Shadow
import org.robolectric.shadows.ShadowAudioTrack
import java.nio.ByteBuffer

/** Takes as long to play something as a television does, by the clock of the test. The one it replaces is done at once. */
@Implements(AudioTrack::class)
class PatientAudioTrack : ShadowAudioTrack() {
	@RealObject
	private lateinit var track: AudioTrack

	/** Frames, since the last flush. */
	private var written = 0L
	private var played = 0.0
	private var updated = 0L

	private val sampleSize get() = if (track.audioFormat == AudioFormat.ENCODING_PCM_FLOAT) Float.SIZE_BYTES else Short.SIZE_BYTES
	private val frameSize get() = track.channelCount * sampleSize

	private fun update() {
		val now = SystemClock.elapsedRealtime()
		if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
			played = (played + (now - updated) * track.sampleRate / 1e3).coerceAtMost(written.toDouble())
		}
		updated = now
	}

	@Implementation
	override fun getPlaybackHeadPosition(): Int {
		update()
		return played.toInt()
	}

	@Implementation
	override fun play() {
		update()
		super.play()
	}

	@Implementation
	fun pause() {
		update()
		Shadow.directlyOn<Unit, AudioTrack>(track, AudioTrack::class.java, "pause")
	}

	@Implementation
	override fun flush() {
		super.flush()
		written = 0
		played = 0.0
	}

	@Implementation
	override fun native_write_native_bytes(data: ByteBuffer, position: Int, size: Int, format: Int, isBlocking: Boolean): Int {
		update()
		val free = track.bufferSizeInFrames - (written - played.toLong())
		val frames = free.coerceIn(0, (size / frameSize).toLong())
		written += frames
		return frames.toInt() * frameSize
	}
}
