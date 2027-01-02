package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import app.crackflix.tv.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** A press that was meant for the page before must not answer the question that has just appeared. */
class DoublePressFlowTest : AppTest() {
	private val quickly = listOf(60L, 200L, 400L)

	@Before
	fun setUp() = setUpRequests()

	private fun openConnected() {
		openApp()
		waitForText("Recently added Movies")
		connectRequests()
	}

	@Test
	fun aDoublePressOnRequestOnlyAsks() {
		openConnected()
		openRoute(Route.SeerrTitle(isMovie = true, 501))
		waitForFocus("actions:request")
		quickly.forEach { gap ->
			pressTwice(gap)
			settle(1_000)
			assertEquals("$gap ms between the presses", emptyList<Any>(), seerr.writes)
			waitForFocus("buttons:confirm")
			press(KEYCODE_BACK)
			waitForFocus("actions:request")
		}
		press(KEYCODE_DPAD_CENTER)
		answerWith("buttons:confirm")
		waitForText("Requested Salt & Iron")
		assertEquals(1, seerr.writes.size)
	}

	@Test
	fun aDoublePressOnRequestLeavesTheSeasonsAsTheyWere() {
		openConnected()
		openRoute(Route.SeerrTitle(isMovie = false, 501))
		waitForFocus("actions:request")
		quickly.forEach { gap ->
			pressTwice(gap)
			waitForText("Request 3 seasons")
			waitForFocus("list:all")
			press(KEYCODE_BACK)
			waitForFocus("actions:request")
		}
	}

	@Test
	fun aDoublePressOnTheRailDoesNotConnectTheProfile() {
		openApp()
		waitForText("Recently added Movies")
		waitFor("the first card") { focused?.startsWith("row-") == true }
		quickly.forEach { gap ->
			press(KEYCODE_BACK)
			waitFor("Seerr in the rail") {
				if (focused != "rail:Seerr") press(KEYCODE_DPAD_DOWN)
				focused == "rail:Seerr"
			}
			pressTwice(gap)
			settle(1_000)
			waitForFocus("content:connect")
			press(KEYCODE_BACK, KEYCODE_BACK)
		}
		assertEquals(emptyList<Any>(), jellyfin.approvedCodes)
	}
}
