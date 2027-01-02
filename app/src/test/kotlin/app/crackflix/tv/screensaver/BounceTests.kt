package app.crackflix.tv.screensaver

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BounceTests {
	private val screen = Size(1920f, 1080f)
	private val logo = Size(400f, 100f)
	private val clock = Rect(1600f, 0f, 1920f, 120f)

	private fun Bounce.step(distance: Float = 2f, size: Size = logo, obstacle: Rect? = clock) = move(distance, size, screen, obstacle)

	private fun Bounce.box(size: Size = logo) =
		Rect(center.x - size.width / 2, center.y - size.height / 2, center.x + size.width / 2, center.y + size.height / 2)

	@Test
	fun itTurnsAroundAtEveryEdge() {
		val right = Bounce(Offset(1719f, 500f), Offset(1f, 1f)).step()
		assertEquals(Bounce(Offset(1720f, 502f), Offset(-1f, 1f)), right)
		assertEquals(Bounce(Offset(1718f, 504f), Offset(-1f, 1f)), right.step())
		assertEquals(Bounce(Offset(200f, 498f), Offset(1f, -1f)), Bounce(Offset(201f, 500f), Offset(-1f, -1f)).step())
		assertEquals(Bounce(Offset(498f, 50f), Offset(-1f, 1f)), Bounce(Offset(500f, 51f), Offset(-1f, -1f)).step())
		assertEquals(Bounce(Offset(502f, 1030f), Offset(1f, -1f)), Bounce(Offset(500f, 1029f), Offset(1f, 1f)).step())
	}

	@Test
	fun aCornerTurnsItBackTheWayItCame() {
		assertEquals(Bounce(Offset(200f, 50f), Offset(1f, 1f)), Bounce(Offset(201f, 51f), Offset(-1f, -1f)).step())
	}

	@Test
	fun itBouncesOffTheSideAndTheBottomOfTheClock() {
		assertEquals(Bounce(Offset(1400f, 102f), Offset(-1f, 1f)), Bounce(Offset(1399f, 100f), Offset(1f, 1f)).step())
		assertEquals(Bounce(Offset(1602f, 170f), Offset(1f, 1f)), Bounce(Offset(1600f, 171f), Offset(1f, -1f)).step())
	}

	@Test
	fun withoutAClockItUsesTheWholeScreen() {
		assertEquals(Bounce(Offset(1401f, 102f), Offset(1f, 1f)), Bounce(Offset(1399f, 100f), Offset(1f, 1f)).step(obstacle = null))
	}

	@Test
	fun itNeverLeavesTheScreenOrCoversTheClock() {
		var bounce = Bounce(Offset(248f, 976f), Offset(1f, -1f))
		val whole = Rect(Offset.Zero, screen)
		var bouncesOffClock = 0
		repeat(200_000) {
			val next = bounce.step(distance = 1.7f)
			val box = next.box()
			assertEquals(box, box.intersect(whole))
			assertFalse("$next", box.deflate(.01f).overlaps(clock))
			if (next.direction != bounce.direction && box.inflate(.01f).overlaps(clock)) bouncesOffClock++
			bounce = next
		}
		assertTrue("$bouncesOffClock", bouncesOffClock > 5)
	}

	@Test
	fun aLargerLogoMovesOutOfTheWay() {
		val large = Size(600f, 150f)
		// It would hang over the edge in one case, and over the clock in the other.
		assertEquals(Offset(300f, 1005f), Bounce(Offset(200f, 1030f), Offset(1f, -1f)).step(0f, large).center)
		assertEquals(Offset(1500f, 195f), Bounce(Offset(1500f, 170f), Offset(1f, -1f)).step(0f, large).center)
		assertEquals(Offset(1300f, 80f), Bounce(Offset(1390f, 80f), Offset(1f, 1f)).step(0f, large).center)
	}
}
