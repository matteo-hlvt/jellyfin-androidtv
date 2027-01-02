package app.crackflix.tv.ui.login

import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BylineTest : ScreenTest() {
	private lateinit var byline: Byline
	private val isPageVisible = CompletableDeferred<Unit>()

	private fun show(
		text: String = "by example.com",
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
	) = showInWindow(appearance, direction) {
		val typed = rememberTypedByline(text, isPageVisible::await)!!
		SideEffect { byline = typed }
		QuickConnectScreen(
			QuickConnectState(LoginFixtures.frame.copy(byline = typed), LoginFixtures.server, LoginFixtures.code("482917"), LoginFixtures.QrUrl),
			QuickConnectActions(),
		)
	}

	/** The parts of the line that differ from the rest of it. */
	private fun partsOf(text: String) = compose.onNodeWithText(text).fetchSemanticsNode().config[SemanticsProperties.Text].single()
		.run { spanStyles.filter { it.item.fontWeight == FontWeight.Bold && it.start < it.end }.map { substring(it.start, it.end) } }

	@Test
	fun typesItselfOnceThePageCanBeSeen() {
		show()
		settle(5_000)
		assertEquals("letters behind the intro", 0, byline.letters)
		capture("01-login-byline-empty")

		isPageVisible.complete(Unit)
		settle(1_000)
		assertTrue("some letters", byline.letters in 1..<byline.text.length)
		capture("01-login-byline-typing")
		settle(1_000)
		assertEquals("all letters", byline.text.length, byline.letters)
		assertTrue(byline.hasCursor)
		capture("01-login-byline")
	}

	@Test
	fun theCursorBlinksAfterThat() {
		show()
		isPageVisible.complete(Unit)
		settle(2_000)
		// The cursor rests in tests whose clock runs by itself.
		compose.mainClock.autoAdvance = false
		val seen = List(8) {
			compose.mainClock.advanceTimeBy(250)
			byline.hasCursor
		}
		assertTrue("$seen", true in seen && false in seen)
	}

	@Test
	fun standsStillWithReducedMotion() {
		isPageVisible.complete(Unit)
		show(appearance = CrackflixAppearance(reduceMotion = true))
		assertEquals(byline.text.length, byline.letters)
		assertTrue(byline.hasCursor)
	}

	@Test
	fun theCursorIsBehindTheLineInEveryLayout() {
		isPageVisible.complete(Unit)
		show(appearance = CrackflixAppearance(light = true, reduceMotion = true), direction = LayoutDirection.Rtl)
		capture("01-login-byline-light-rtl")
		val line = compose.onNodeWithText(byline.text).fetchSemanticsNode().boundsInRoot
		val screen = compose.onRoot().captureToImage().toPixelMap()
		assertEquals(Color(0xFF6E56F8), screen[line.right.toInt() + 6, line.center.y.toInt()])
	}

	@Test
	fun theLastWordIsTheName() {
		show("A server by example.com")
		assertEquals(listOf("example", ".com"), partsOf(byline.text))
	}

	@Test
	fun aNameNeedsNoEnding() {
		show("by Example")
		assertEquals(listOf("Example"), partsOf(byline.text))
	}
}
