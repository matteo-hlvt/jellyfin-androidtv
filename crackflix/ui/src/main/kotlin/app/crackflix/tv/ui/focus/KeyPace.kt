package app.crackflix.tv.ui.focus

import androidx.compose.runtime.Stable
import androidx.compose.ui.input.key.KeyEvent
import app.crackflix.tv.ui.theme.CrackflixMotion

/**
 * Watches how fast direction presses arrive. A held key moves focus at a steady 90 ms per item, and the focus and scroll
 * animations use their shorter timings while it lasts.
 */
@Stable
class KeyPace {
	private var lastAccepted = Long.MIN_VALUE

	/** Whether the last accepted press belongs to a held or very quickly repeated key. */
	var isHeld: Boolean = false
		private set

	/** Registers a direction press. Returns false when it arrived too early after the previous repeat and must be ignored. */
	fun accept(event: KeyEvent): Boolean {
		val native = event.nativeKeyEvent
		val interval = if (lastAccepted == Long.MIN_VALUE) Long.MAX_VALUE else native.eventTime - lastAccepted
		val isRepeat = native.repeatCount > 0
		if (isRepeat && interval in 0 until CrackflixMotion.ScrollRepeat) return false

		isHeld = isRepeat || interval in 0 until CrackflixMotion.RepeatInterval
		lastAccepted = native.eventTime
		return true
	}
}
