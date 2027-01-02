package app.crackflix.tv.screensaver

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.dp

/** The course of the last [BouncingBox], for the one that takes its place. */
class BounceMemory {
	internal var last: Bounce? = null
}

/**
 * Lets [content] bounce around the screen like the logo of a DVD player. It starts in the bottom left corner, or goes on where the
 * previous one in [memory] is.
 *
 * @param obstacle what it bounces off besides the edges of the screen.
 */
@Composable
fun BouncingBox(memory: BounceMemory, obstacle: () -> Rect?, content: @Composable () -> Unit) {
	var bounce by remember { mutableStateOf(memory.last) }
	val area = remember { Area() }

	LaunchedEffect(memory) {
		var last = withInfiniteAnimationFrameNanos { it }
		while (true) {
			withInfiniteAnimationFrameNanos { now ->
				// After a hiccup it goes on where it was instead of jumping ahead.
				val seconds = ((now - last) / 1e9f).coerceAtMost(LongestFrame)
				last = now
				bounce = bounce?.move(seconds * area.screen.width / SecondsPerWidth, area.box, area.screen, obstacle())
				memory.last = bounce
			}
		}
	}

	Layout(content, Modifier.fillMaxSize()) { measurables, constraints ->
		val box = measurables.single().measure(constraints.copy(minWidth = 0, minHeight = 0))
		val screen = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
		val size = Size(box.width.toFloat(), box.height.toFloat())
		area.screen = screen
		area.box = size
		val start = Bounce(
			center = Offset(MarginX.toPx() + size.width / 2, screen.height - MarginY.toPx() - size.height / 2),
			direction = Offset(1f, -1f),
		)
		// Not moved yet, but in a free place: the previous one may have been smaller. Unobserved, or every step would measure it again.
		Snapshot.withoutReadObservation { bounce = (bounce ?: start).move(0f, size, screen, obstacle()) }
		layout(constraints.maxWidth, constraints.maxHeight) {
			box.placeWithLayer(0, 0) {
				val center = bounce?.center ?: return@placeWithLayer
				translationX = center.x - size.width / 2
				translationY = center.y - size.height / 2
			}
		}
	}
}

/** What was measured last. */
private class Area {
	var screen = Size.Zero
	var box = Size.Zero
}

/** How long it would take from one side of the screen to the other. */
private const val SecondsPerWidth = 16
private const val LongestFrame = .1f

// Where the screensaver of the original client has its logo.
private val MarginX = 48.dp
private val MarginY = 27.dp
