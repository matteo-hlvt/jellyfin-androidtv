package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import app.crackflix.tv.navigation.Route
import org.jellyfin.sdk.model.api.BaseItemKind
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/** BACK returns to the card that was opened, also between pages of the same kind. */
class BackFlowTest : AppTest() {
	@Before
	fun setUp() {
		setUpRequests()
		openApp()
		waitFor("the first card") { focused?.startsWith("row-") == true }
	}

	/** Walks to a card, opens it, does something [there] and returns. */
	private fun assertBackReturns(down: Int, right: Int, there: () -> Unit = {}) {
		repeat(down) { press(KEYCODE_DPAD_DOWN) }
		repeat(right) { press(KEYCODE_DPAD_RIGHT) }
		val card = focused
		press(KEYCODE_DPAD_CENTER)
		waitFor("the next page") { focused?.startsWith("actions:") == true }
		settle(1_500)
		there()
		press(KEYCODE_BACK)
		waitFor("the card $card, but it is $focused") { focused == card }
		settle(1_500)
		assertEquals(card, focused)
	}

	@Test
	fun fromAMovieToASimilarOneAndOnToTheNext() {
		openInStack(Route.Item(jellyfin.library.movies[0].id, BaseItemKind.MOVIE))
		waitForFocus("actions:play")
		assertBackReturns(down = 2, right = 2) {
			assertBackReturns(down = 2, right = 1)
		}
	}

	@Test
	fun fromATitleOnTheRequestServerToARecommendedOne() {
		connectRequests()
		openInStack(Route.SeerrTitle(isMovie = true, 501))
		waitForFocus("actions:request")
		assertBackReturns(down = 2, right = 1)
		assertBackReturns(down = 1, right = 0)
	}
}
