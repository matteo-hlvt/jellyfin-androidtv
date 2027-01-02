package app.crackflix.tv.intro

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.FrameLayout
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * What is in front of the page during the intro: its video, and on top of that a black cover, which does all the fading. A video has a
 * surface of its own behind the window, so it cannot fade itself, and the page may only change while the cover is closed.
 *
 * @param isClosed whether the cover starts black. Otherwise the page can still be seen.
 * @param onClick for touch screens and TalkBack. The remote does not get here.
 */
@SuppressLint("ViewConstructor")
internal class IntroCurtain(context: Context, isClosed: Boolean, onClick: () -> Unit) : FrameLayout(context) {
	private val cover = View(context)

	init {
		cover.setBackgroundColor(Color.BLACK)
		cover.alpha = if (isClosed) 1f else 0f
		addView(cover, MATCH_PARENT, MATCH_PARENT)
		setOnClickListener { onClick() }
		// Focus stays with the page, which is setting it up right now.
		isFocusable = false
	}

	/** Puts [video] behind the closed cover. */
	fun add(video: View) {
		setBackgroundColor(Color.BLACK)
		addView(video, 0, LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))
	}

	/** Lets the video be seen, which is still as black as the cover. */
	fun open() {
		cover.alpha = 0f
	}

	/** Takes the video away and leaves the cover, closed if there was something to see. */
	fun clear() {
		if (childCount == 1) return
		cover.alpha = 1f
		removeViewAt(0)
		background = null
	}

	/** Returns when the app has drawn [frames] frames, or if it does not get to that. */
	suspend fun awaitDrawing(frames: Int) {
		withTimeoutOrNull(Patience) {
			repeat(frames) {
				// Without a change there is nothing to draw.
				cover.invalidate()
				awaitFrame()
			}
		}
	}

	/** Fades the cover to [alpha]. Returns in time even if the television does not draw anything at the moment. */
	suspend fun fade(alpha: Float, millis: Long) {
		withTimeoutOrNull(millis + Patience) {
			suspendCancellableCoroutine { continuation ->
				continuation.invokeOnCancellation { cover.animate().cancel() }
				cover.animate().alpha(alpha).setDuration(millis).withEndAction { continuation.resume(Unit) }
			}
		}
		cover.alpha = alpha
	}

	/** Opens the cover within [millis] milliseconds and disappears. */
	fun leave(millis: Long) {
		cover.animate().alpha(0f).setDuration(millis).withEndAction(::remove)
	}

	fun remove() {
		(parent as? ViewGroup)?.removeView(this)
	}

	private companion object {
		const val Patience = 500L
	}
}
