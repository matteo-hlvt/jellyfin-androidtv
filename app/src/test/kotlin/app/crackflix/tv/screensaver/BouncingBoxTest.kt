package app.crackflix.tv.screensaver

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.jellyfin.androidtv.integration.dream.composable.DreamHeader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** On a screen of 1920 × 1080. */
@RunWith(RobolectricTestRunner::class)
class BouncingBoxTest {
	@get:Rule
	val compose = createAndroidComposeRule<ComponentActivity>()

	private var clock: Rect? by mutableStateOf(null)

	private fun show(memory: BounceMemory, showClock: Boolean = true) {
		compose.setContent {
			Box(Modifier.fillMaxSize()) {
				BouncingBox(memory, { clock }) { Box(Modifier.size(200.dp, 50.dp).testTag("logo")) }
				DreamHeader(showClock) { clock = it }
			}
		}
		compose.waitForIdle()
	}

	private val logo get() = compose.onNodeWithTag("logo").fetchSemanticsNode().boundsInRoot

	@Test
	fun theFirstLogoStartsInTheBottomLeftCorner() {
		show(BounceMemory())
		assertEquals(Rect(Offset(96f, 926f), Size(400f, 100f)), logo)
	}

	@Test
	fun theClockWithTheDateIsInTheWay() {
		val course = Bounce(Offset(1690f, 90f), Offset(1f, -1f))
		show(BounceMemory().apply { last = course })
		val clock = clock!!
		val seen = compose.onNode(hasContentDescription(":", substring = true)).fetchSemanticsNode().boundsInRoot
		// From the corner of the screen to the date, and no further.
		assertEquals(Offset(1920f, 0f), clock.topRight)
		assertEquals(seen.bottomLeft, clock.bottomLeft)
		assertTrue("$clock", clock.width in 200f..340f && clock.height in 60f..130f)

		val next = course.move(0f, Size(400f, 100f), Size(1920f, 1080f), clock)
		assertFalse(Rect(next.center - Offset(200f, 50f), Size(400f, 100f)).deflate(.01f).overlaps(clock))
	}

	@Test
	fun withoutAClockNothingIsInTheWay() {
		show(BounceMemory().apply { last = Bounce(Offset(1690f, 90f), Offset(1f, -1f)) }, showClock = false)
		assertNull(clock)
		assertEquals(Rect(Offset(1490f, 40f), Size(400f, 100f)), logo)
	}
}
