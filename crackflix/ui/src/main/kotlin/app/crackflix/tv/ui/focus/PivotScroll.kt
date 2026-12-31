package app.crackflix.tv.ui.focus

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.MutatePriority
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Scrolls a container so the focused child holds its pivot. A new target replaces the running animation, it never queues, and a
 * held key switches to a steady pace per item.
 *
 * @param offset current scroll offset in pixels, measured from the very start of the content.
 * @param jump moves instantly to an offset. Used when the target is far away, so the rows in between are not composed.
 */
@Stable
class PivotScroller internal constructor(
	private val scope: CoroutineScope,
	private val state: ScrollableState,
	private val pace: KeyPace,
	private val instant: Boolean,
	private val offset: () -> Float,
	private val jump: suspend (Float) -> Unit,
) {
	private var job: Job? = null
	private var target = Float.NaN

	/** Scrolls until the offset is [target], or as close as the content allows. */
	fun scrollTo(target: Float, viewport: Float) {
		if (target == this.target && job?.isActive == true) return
		this.target = target
		job?.cancel()
		job = scope.launch {
			var distance = target - offset()
			if (abs(distance) < 1f) return@launch
			if (abs(distance) > viewport * 2f) {
				// Land one viewport away and glide the rest, so a jump still reads as movement.
				jump(target - viewport * if (distance > 0) .5f else -.5f)
				distance = target - offset()
			}

			state.scroll(MutatePriority.UserInput) {
				if (!instant) {
					var moved = 0f
					animate(
						initialValue = 0f,
						targetValue = distance,
						animationSpec = if (pace.isHeld) tween(CrackflixMotion.ScrollRepeat, easing = LinearEasing)
						else tween(CrackflixMotion.Scroll, easing = CrackflixMotion.Arrive),
					) { value, _ ->
						scrollBy(value - moved)
						moved = value
					}
				}
				// Rounding while animating can leave a sub-pixel remainder.
				scrollBy(target - offset())
			}
		}
	}
}

/** A scroller for a lazy list. [start] returns the offset of an item from the start of the content, in pixels. */
@Composable
fun rememberPivotScroller(state: LazyListState, start: (index: Int) -> Float): PivotScroller {
	val scope = rememberCoroutineScope()
	val pace = LocalFocusHost.current.pace
	val instant = CrackflixTheme.appearance.reduceMotion
	val currentStart = rememberUpdatedState(start)
	return remember(state, scope, pace, instant) {
		PivotScroller(
			scope = scope,
			state = state,
			pace = pace,
			instant = instant,
			offset = { currentStart.value(state.firstVisibleItemIndex) + state.firstVisibleItemScrollOffset },
			jump = { target ->
				val count = state.layoutInfo.totalItemsCount
				var index = 0
				while (index + 1 < count && currentStart.value(index + 1) <= target) index++
				state.scrollToItem(index, (target - currentStart.value(index)).toInt().coerceAtLeast(0))
			},
		)
	}
}

/** A scroller for a vertical lazy grid whose rows are all [pitch] pixels apart. */
@Composable
fun rememberPivotScroller(state: LazyGridState, columns: Int, pitch: Float): PivotScroller {
	val scope = rememberCoroutineScope()
	val pace = LocalFocusHost.current.pace
	val instant = CrackflixTheme.appearance.reduceMotion
	return remember(state, scope, pace, instant, columns, pitch) {
		PivotScroller(
			scope = scope,
			state = state,
			pace = pace,
			instant = instant,
			offset = { state.firstVisibleItemIndex / columns * pitch + state.firstVisibleItemScrollOffset },
			jump = { target ->
				val row = (target / pitch).toInt().coerceAtLeast(0)
				state.scrollToItem(row * columns, (target - row * pitch).toInt().coerceAtLeast(0))
			},
		)
	}
}
