package app.crackflix.tv.ui.theme

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing

/** Focus and scroll timing. All durations are milliseconds. */
object CrackflixMotion {
	/** Emphasised decelerate, for everything that arrives. */
	val Arrive: Easing = CubicBezierEasing(.2f, 0f, 0f, 1f)

	/** Accelerate, for the item that loses focus. */
	val Leave: Easing = CubicBezierEasing(.4f, 0f, 1f, 1f)

	const val FocusEnter = 140
	const val RingEnter = 80
	const val FocusExit = 100

	/** Focus transition while a direction key is held. The scale snaps. */
	const val FocusRepeat = 60

	const val Scroll = 240

	/** Time per item while a direction key is held. */
	const val ScrollRepeat = 90

	const val HeaderCollapse = 200

	/** Presses closer together than this count as a held key. */
	const val RepeatInterval = 120L

	/** Delay before the hero or detail pill follows focus. */
	const val ReflectionDebounce = 180L

	/** Scale of focused artwork. Controls never scale. */
	const val FocusScale = 1.045f
}
