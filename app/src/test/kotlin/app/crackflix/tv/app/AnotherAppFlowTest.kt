package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import app.crackflix.tv.navigation.Route
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** What is left of requests after a look at the home screen or a trailer in another app, with the same person in front of the television. */
class AnotherAppFlowTest : AppTest() {
	@Before
	fun setUp() {
		setUpRequests()
		openApp()
		waitForText("Recently added Movies")
		connectRequests()
	}

	private fun isShown(text: String) = compose.onAllNodes(hasText(text, substring = true)).fetchSemanticsNodes().isNotEmpty()

	/** Gives a slow server time for all its answers. */
	private fun waitForAnswers() = repeat(30) {
		Thread.sleep(50)
		settle(200)
	}

	@Test
	fun aConfirmedRequestGoesOn() {
		openRoute(Route.SeerrTitle(isMovie = true, 501))
		waitForFocus("actions:request")
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("buttons:confirm")
		seerr.latencyMillis = 300
		answerWith("buttons:confirm")
		leaveAndReturn()
		waitFor("the request") { seerr.writes.isNotEmpty() }
		assertEquals(listOf(RequestAccounts[0]), seerr.writes.map { it.accountId })
		waitForFocus("actions:status")
	}

	@Test
	fun theMenuDoesNotOpenAgainByItself() {
		openRoute(Route.SeerrTitle(isMovie = true, 503, asks = true))
		waitForFocus("buttons:confirm")
		press(KEYCODE_BACK)
		waitForFocus("actions:request")
		seerr.latencyMillis = 300
		leaveAndReturn()
		waitForAnswers()
		assertEquals("actions:request", focused)
	}

	@Test
	fun theSearchIsStillThere() {
		openRoute(Route.SeerrSearch("salt"))
		waitForText("Salt & Iron")
		val before = focused
		leaveAndReturn()
		waitForAnswers()
		assertTrue(isShown("Salt & Iron"))
		assertEquals("Still on the search page", before, focused)
	}

	@Test
	fun theSearchOfTheLibraryStillOffersWhatIsMissing() {
		openRoute(Route.Search("lamplighter"))
		waitForText("The Lamplighter's Year")
		leaveAndReturn()
		waitForAnswers()
		assertTrue(isShown("The Lamplighter's Year"))
	}

	@Test
	fun theCalendarStaysInTheWeekThatWasChosen() {
		openRoute(Route.Calendar)
		waitFor("the calendar") { focused?.startsWith("content") == true || focused?.startsWith("toolbar") == true }
		repeat(3) { press(KEYCODE_DPAD_UP) }
		waitFor("the way to the next week") {
			if (focused != "toolbar:next") press(KEYCODE_DPAD_RIGHT)
			focused == "toolbar:next"
		}
		val thisWeek = week
		press(KEYCODE_DPAD_CENTER)
		waitForAnswers()
		val nextWeek = week
		assertNotEquals(thisWeek, nextWeek)
		leaveAndReturn()
		waitForAnswers()
		assertEquals(nextWeek, week)
	}

	/** The week on screen, such as "WEEK 2 · JAN 3 – 9 2027". */
	private val week: String
		get() = compose.onNode(hasText("WEEK ", substring = true)).fetchSemanticsNode().config[SemanticsProperties.Text].single().text
}
