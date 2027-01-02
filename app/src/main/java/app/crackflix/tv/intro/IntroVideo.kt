package app.crackflix.tv.intro

import android.annotation.SuppressLint
import android.content.Context
import android.media.MediaPlayer
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.audio.AudioFocusRequestCompat
import androidx.media3.common.audio.AudioManagerCompat
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.androidtv.BuildConfig
import timber.log.Timber

/** The video of the intro. It plays once, and starts by itself as soon as its [view] is on the screen, but without sound. */
interface IntroVideo {
	val view: View

	/** Returns when the first picture is there, which is black, or false when there will be none. */
	suspend fun awaitPicture(): Boolean

	/** Turns the sound on, now that the video can be seen. It starts again if it is not at its black beginning any more. */
	suspend fun begin()

	/** Returns when there is nothing new to see or hear any more, or when the video cannot go on. */
	suspend fun awaitEnd()

	/** Stops the video and gives its decoder back. The last picture stays in the [view], if the television can do that. */
	fun release()
}

/**
 * Plays the intro that comes with the app, with the player of the television itself. That one works outside the app, so the pictures come
 * at an even pace from the start, no matter how busy the app is with loading. On a Shield, ExoPlayer needed almost half of the video
 * for that.
 */
@OptIn(UnstableApi::class)
class PlatformIntroVideo(context: Context, introResource: Int = BuildConfig.CRACKFLIX_INTRO) : IntroVideo {
	private val surface = SurfaceView(context).apply {
		// In front of the surface of the title, and still behind everything the app draws.
		setZOrderMediaOverlay(true)
	}
	override val view = AspectRatioFrameLayout(context).apply {
		setAspectRatio(AspectRatio)
		addView(surface)
	}

	private val hasPicture = CompletableDeferred<Boolean>()
	private val hasEnded = CompletableDeferred<Unit>()
	private var isPrepared = false
	private var hasSurface = false
	private var isStarted = false

	private val sound = AudioAttributes.Builder()
		.setUsage(C.USAGE_MEDIA)
		.setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
		.build()

	/** The music of another app becomes quieter for these few seconds. */
	private val focus = AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
		.setAudioAttributes(sound)
		.setOnAudioFocusChangeListener {}
		.build()
	private val audioManager = AudioManagerCompat.getAudioManager(context)

	private val player = MediaPlayer()

	private val screen = object : SurfaceHolder.Callback {
		override fun surfaceCreated(holder: SurfaceHolder) {
			player.setDisplay(holder)
			hasSurface = true
			start()
		}

		override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

		override fun surfaceDestroyed(holder: SurfaceHolder) = player.setDisplay(null)
	}

	init {
		surface.holder.addCallback(screen)
		player.setOnPreparedListener {
			isPrepared = true
			start()
		}
		player.setOnInfoListener { _, what, _ ->
			onInfo(what)
			true
		}
		player.setOnCompletionListener { end() }
		player.setOnErrorListener { _, what, extra ->
			Timber.w("The intro cannot be played (%d, %d)", what, extra)
			end()
			true
		}
		if (introResource == 0) end()
		else runCatching {
			context.resources.openRawResourceFd(introResource).use { player.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
			player.setAudioAttributes(sound.platformAudioAttributes)
			player.setVolume(0f, 0f)
			player.prepareAsync()
		}.onFailure { error ->
			Timber.w(error, "The intro cannot be opened")
			end()
		}
	}

	/** Takes what the player says about the picture. Older televisions do not know the second name, but the app only needs its number. */
	@SuppressLint("InlinedApi")
	private fun onInfo(what: Int) {
		when (what) {
			MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START -> hasPicture.complete(true)
			// The decoder has failed. That is no error for the player, which goes on with the sound in front of a black screen.
			MediaPlayer.MEDIA_INFO_VIDEO_NOT_PLAYING -> {
				if (!hasEnded.isCompleted) Timber.w("The intro has lost its picture")
				end()
			}
		}
	}

	/** Without a surface it would already be running before anybody can see it. */
	private fun start() {
		if (!isPrepared || !hasSurface) return
		AudioManagerCompat.requestAudioFocus(audioManager, focus)
		player.start()
		isStarted = true
	}

	private fun end() {
		hasPicture.complete(false)
		hasEnded.complete(Unit)
	}

	override suspend fun awaitPicture(): Boolean {
		while (true) {
			withTimeoutOrNull(PollTime) { hasPicture.await() }?.let { return it }
			// Not every television tells when the first picture is there, but the video does not move on without it.
			if (isStarted && player.currentPosition > PictureTime && player.videoWidth > 0) return true
		}
	}

	override suspend fun begin() {
		if (player.currentPosition > BlackTime) {
			Timber.i("The intro starts again from %d ms", player.currentPosition)
			if (runCatching { player.seekTo(0) }.isFailure) return end()
			withTimeoutOrNull(SeekTime) { while (player.currentPosition == 0) delay(PollTime) }
		}
		player.setVolume(1f, 1f)
	}

	override suspend fun awaitEnd() {
		while (!hasEnded.isCompleted) {
			// Before the video runs, the player takes the question for its length as a mistake and gives up.
			val left = if (isStarted) (player.duration - StillTime - player.currentPosition).toLong() else PollTime
			if (left <= 0) return
			withTimeoutOrNull(left.coerceAtLeast(PollTime)) { hasEnded.await() }
		}
	}

	override fun release() {
		surface.holder.removeCallback(screen)
		player.release()
		AudioManagerCompat.abandonAudioFocusRequest(audioManager, focus)
		end()
	}

	private companion object {
		const val AspectRatio = 16f / 9

		/** How long the video is black and silent, or as good as that. */
		const val BlackTime = 400

		/** How long nothing moves or sounds at the end of the video. It can just as well fade away already. */
		const val StillTime = 300

		/** Where it must have had a picture, on a television that does not tell. */
		const val PictureTime = 1_000
		const val PollTime = 20L
		const val SeekTime = 1_000L
	}
}
