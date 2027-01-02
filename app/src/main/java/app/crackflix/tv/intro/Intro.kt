package app.crackflix.tv.intro

import android.content.Context
import android.view.KeyEvent
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.lifecycleScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.RenderersFactory
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventHandler
import androidx.navigationevent.NavigationEventInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.yield
import timber.log.Timber

/** How far the intro is. */
enum class IntroPhase {
	/** Black, until the video has a picture. */
	Starting,

	/** The video plays, or its last picture fades away. */
	Playing,

	/** Black again, while the television turns to what comes next. */
	Changing,

	/** Still black. The page behind it may start now, and appears as soon as it has something to show. */
	Opening,

	/** Nothing is in front of the page. */
	Over;

	/** Whether the page has to wait with everything that is meant to be seen or heard. */
	val isCovering get() = this < Opening
}

/**
 * The intro of Crackflix. It plays in front of a page, which loads behind it in the meantime. OK skips the rest of it, and a video that
 * does not play counts as over, so nothing ever waits much longer than the video takes. Everything runs on the main thread.
 */
class Intro(private val createVideo: (Context) -> IntroVideo) {
	private val _phase = MutableStateFlow(IntroPhase.Over)
	val phase = _phase.asStateFlow()
	val isCovering get() = phase.value.isCovering

	private var showing: Showing? = null

	/** Whether the video has a decoder. The threads of other players look at this too. */
	@Volatile
	private var hasDecoder = false

	/** Keys that were pressed during the intro and are still down. */
	private val heldKeys = mutableSetOf<Int>()

	/** Plays while the app opens in [activity]. There is nothing to go back to yet, so BACK closes the app. */
	fun playAtStart(activity: ComponentActivity) = play(Showing(activity, activity, isAtStart = true, awaitPicture = {}, awaitContent = {}))

	/**
	 * Plays before [page], which has just been opened and handles BACK itself. Once the video is over, the page does not get long for
	 * either of these:
	 *
	 * @param awaitPicture returns when its title could start to run. By then the television has got the first picture of it.
	 * @param awaitContent returns when the page has something to show.
	 */
	fun playBefore(page: Fragment, awaitPicture: suspend () -> Unit, awaitContent: suspend () -> Unit) =
		play(Showing(page.requireActivity(), page, isAtStart = false, awaitPicture, awaitContent))

	private fun play(next: Showing) {
		showing?.close()
		showing = next
		next.start()
	}

	/** Ends the intro early. */
	fun skip() {
		showing?.skip()
	}

	/** Returns when the page may start, which is right away without an intro. */
	suspend fun awaitEnd() = await(IntroPhase.Opening)

	/** Returns when nobody notices if the television goes black for a moment, which many do to change their refresh rate. */
	suspend fun awaitDark() = await(IntroPhase.Changing)

	private suspend fun await(next: IntroPhase) {
		if (phase.value >= next) return
		phase.first { it >= next }
		// When a page closes, its intro is the first to go. Whoever waited for that has to see that the page is gone as well.
		yield()
	}

	/**
	 * Keeps a player that gets ready behind the intro away from the decoder and the sound output until the video has let go of them. Not
	 * every television can play two videos at once, and a player that finds no decoder would settle for a slow one.
	 */
	@OptIn(UnstableApi::class)
	fun hold(renderers: RenderersFactory): RenderersFactory =
		if (hasDecoder) HeldRenderersFactory(renderers) { hasDecoder } else renderers

	/**
	 * Gives the remote to the intro until the page can be seen. Otherwise a double press would skip the intro and open something as well.
	 *
	 * @return whether [event] ends here.
	 */
	fun onKeyEvent(event: KeyEvent): Boolean {
		val key = event.keyCode
		val isForThePage = phase.value == IntroPhase.Over || key in PassingKeys
		if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
			if (isForThePage) {
				heldKeys -= key
				return false
			}
			heldKeys += key
			// Before there is a picture this is rather the second half of a double press on what opened the page.
			if (key in SkippingKeys && phase.value == IntroPhase.Playing) skip()
			return true
		}
		// The end of a press that began on the page before.
		if (key !in heldKeys) return !isForThePage
		if (event.action == KeyEvent.ACTION_UP) heldKeys -= key
		return true
	}

	/** One time that the intro plays: in the window of [activity], for as long as [owner] is on the screen. */
	private inner class Showing(
		private val activity: ComponentActivity,
		private val owner: LifecycleOwner,
		private val isAtStart: Boolean,
		private val awaitPicture: suspend () -> Unit,
		private val awaitContent: suspend () -> Unit,
	) : LifecycleEventObserver {
		private val video = createVideo(activity)
		private val curtain = IntroCurtain(activity, isClosed = isAtStart, onClick = ::skip)
		private var isReleased = false

		/** Everything from the first black to the page behind it. */
		private var course: Job? = null

		/** The part of it with the video, which can end early. */
		private var playing: Job? = null

		private val back = object : NavigationEventHandler<NavigationEventInfo>(NavigationEventInfo.None, isBackEnabled = true) {
			override fun onBackCompleted() {
				// It can take a moment until the television shows something else. The page must not appear in the meantime.
				course?.cancel()
				release()
				curtain.clear()
				activity.finish()
			}
		}

		fun start() {
			_phase.value = IntroPhase.Starting
			hasDecoder = true
			// Not in the content of the activity, which may be set later and would replace it.
			(activity.window.decorView as ViewGroup).addView(curtain, MATCH_PARENT, MATCH_PARENT)
			// The page behind it adds handlers of its own while it loads, and would get BACK first.
			if (isAtStart) activity.navigationEventDispatcher.addHandler(back, NavigationEventDispatcher.PRIORITY_OVERLAY)
			owner.lifecycle.addObserver(this)
			course = activity.lifecycleScope.launch { run() }
		}

		private suspend fun run() = coroutineScope {
			val watching = launch { watch() }
			playing = watching
			watching.join()
			// Without a fade if it was skipped. That needs many frames, and an app that is busy with the page would keep the viewer waiting.
			if (phase.value == IntroPhase.Playing && !watching.isCancelled) {
				// The title gets the decoder while the last picture fades away.
				release()
				curtain.fade(1f, EndTime)
			}
			release()
			curtain.clear()
			back.remove()
			_phase.value = IntroPhase.Changing
			// The title must not run before it can be seen. There is none when the app opens.
			val isReady = isAtStart || withTimeoutOrNull(ContentTime) {
				awaitPicture()
				curtain.awaitDrawing(ChangeFrames)
			} != null
			_phase.value = IntroPhase.Opening
			if (isReady) withTimeoutOrNull(ContentTime) { awaitContent() }
			curtain.awaitDrawing(PageFrames)
			curtain.fade(0f, OpenTime)
			curtain.remove()
			end()
		}

		/** Returns at the end of the video, or when it turns out not to play. */
		private suspend fun watch() {
			if (!isAtStart) curtain.fade(1f, CloseTime)
			curtain.add(video.view)
			if (!awaitVideo()) return Timber.w("The intro has no picture")
			curtain.awaitDrawing(ChangeFrames)
			video.begin()
			curtain.open()
			// The main thread is about to be busy with the page.
			curtain.awaitDrawing(PageFrames)
			_phase.value = IntroPhase.Playing
			withTimeoutOrNull(PlayTime) { video.awaitEnd() }
		}

		/**
		 * Returns whether the video gets a picture in time. That is measured in steps, because a television that stands still only uses up one
		 * of them: right after the app was installed, a Shield did so for five seconds.
		 */
		private suspend fun awaitVideo(): Boolean {
			repeat(StartSteps) {
				withTimeoutOrNull(StepTime) { video.awaitPicture() }?.let { return it }
			}
			return false
		}

		fun skip() {
			playing?.cancel()
		}

		/** Ends at once, because nobody sees the page any more. */
		fun close() {
			course?.cancel()
			release()
			curtain.clear()
			curtain.leave(OpenTime)
			end()
		}

		private fun release() {
			if (isReleased) return
			isReleased = true
			video.release()
			hasDecoder = false
		}

		private fun end() {
			release()
			back.remove()
			owner.lifecycle.removeObserver(this)
			showing = null
			_phase.value = IntroPhase.Over
		}

		override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
			if (event == Lifecycle.Event.ON_STOP || event == Lifecycle.Event.ON_DESTROY) close()
		}
	}

	private companion object {
		/** How long the page before takes to turn black. */
		const val CloseTime = 200L

		/** How long the video may take to its first picture. It is in the app, so usually that is a fraction of a second. */
		const val StartSteps = 40
		const val StepTime = 100L

		/** Somewhat longer than the video, in case it gets stuck. */
		const val PlayTime = 9_000L

		/** How long the last picture takes to fade away. */
		const val EndTime = 300L

		/** How long it stays black for a page that has nothing to show yet. */
		const val ContentTime = 700L

		/** How long the page takes to appear. */
		const val OpenTime = 300L

		/**
		 * How many frames the app draws after the first picture of a video, before that one goes on. When memory is short, a television can stand
		 * still for two seconds at this point, while the video runs on unseen. An app only notices after the few frames it can draw in advance.
		 */
		const val ChangeFrames = 5

		/** How many frames it takes to show what has changed in the app. */
		const val PageFrames = 2

		val SkippingKeys = setOf(
			KeyEvent.KEYCODE_DPAD_CENTER,
			KeyEvent.KEYCODE_ENTER,
			KeyEvent.KEYCODE_NUMPAD_ENTER,
			KeyEvent.KEYCODE_BUTTON_A,
			KeyEvent.KEYCODE_SPACE,
			KeyEvent.KEYCODE_MEDIA_PLAY,
			KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE,
			KeyEvent.KEYCODE_MEDIA_NEXT,
			KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
			KeyEvent.KEYCODE_MEDIA_SKIP_FORWARD,
		)

		/** What works as always: leaving, and the volume. */
		val PassingKeys = setOf(
			KeyEvent.KEYCODE_BACK,
			KeyEvent.KEYCODE_ESCAPE,
			KeyEvent.KEYCODE_BUTTON_B,
			KeyEvent.KEYCODE_MEDIA_STOP,
			KeyEvent.KEYCODE_VOLUME_UP,
			KeyEvent.KEYCODE_VOLUME_DOWN,
			KeyEvent.KEYCODE_VOLUME_MUTE,
			KeyEvent.KEYCODE_MUTE,
		)
	}
}
