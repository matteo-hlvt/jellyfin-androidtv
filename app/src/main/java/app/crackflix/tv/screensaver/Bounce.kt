package app.crackflix.tv.screensaver

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import kotlin.math.abs

/**
 * Where something is that bounces around the screen, and where it goes. It is followed by its [center], so that something of another
 * size can take over its course.
 *
 * @param direction 1 or -1 for each axis, as it always moves diagonally.
 */
internal data class Bounce(val center: Offset, val direction: Offset) {
	/**
	 * Moves something of [size] by [distance] along both axes, and turns it around at the edges of [screen] and [obstacle]. It is put in
	 * the nearest free place first if it is not in one, because it or [obstacle] has become larger.
	 */
	fun move(distance: Float, size: Size, screen: Size, obstacle: Rect?): Bounce {
		// Both for the center alone, so the size does not matter below.
		val free = Rect(size.width / 2, size.height / 2, screen.width - size.width / 2, screen.height - size.height / 2)
		val blocked = obstacle?.run {
			Rect(left - size.width / 2, top - size.height / 2, right + size.width / 2, bottom + size.height / 2)
		}

		val start = center.within(free).outside(blocked, free)
		var (x, y) = start
		var (directionX, directionY) = direction

		x += directionX * distance
		if (blocked.covers(x, y)) {
			x = if (start.x <= blocked!!.left) blocked.left else blocked.right
			directionX = -directionX
		}
		if (x <= free.left) directionX = abs(directionX) else if (x >= free.right) directionX = -abs(directionX)
		x = x.coerceIn(free.left, free.right)

		y += directionY * distance
		if (blocked.covers(x, y)) {
			y = if (start.y <= blocked!!.top) blocked.top else blocked.bottom
			directionY = -directionY
		}
		if (y <= free.top) directionY = abs(directionY) else if (y >= free.bottom) directionY = -abs(directionY)
		y = y.coerceIn(free.top, free.bottom)

		return Bounce(Offset(x, y), Offset(directionX, directionY))
	}
}

/** Touching the edge is not covered yet. */
private fun Rect?.covers(x: Float, y: Float) = this != null && x > left && x < right && y > top && y < bottom

private fun Offset.within(free: Rect) = Offset(x.coerceIn(free.left, free.right), y.coerceIn(free.top, free.bottom))

private fun Offset.outside(blocked: Rect?, free: Rect): Offset {
	if (blocked == null || !blocked.covers(x, y)) return this
	return listOf(copy(x = blocked.left), copy(x = blocked.right), copy(y = blocked.top), copy(y = blocked.bottom))
		.filter { it.within(free) == it }
		.minByOrNull { (it - this).getDistanceSquared() }
		?: this
}
