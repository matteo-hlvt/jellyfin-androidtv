package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.id
import app.crackflix.tv.userData
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.playback.ExternalPlayerActivity
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchFlowTest : AppTest() {
	/** Opens the page from the rail, which is one step above Home. */
	private fun openSearch() {
		openApp()
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_BACK, KEYCODE_DPAD_UP, KEYCODE_DPAD_CENTER)
		waitForFocus("content:A")
	}

	@Test
	fun typingFindsTitlesAndBackReturnsToThem() {
		jellyfin.watched[jellyfin.userA.id to id(1002)] = userData(position = 30 * TicksPerMinute)
		openSearch()
		waitForText("Suggestions")
		capture("app-search-suggestions")

		type("mer")
		waitForText("Matches")
		// The best match is a series, although the server lists movies first.
		waitForText("TV show · From library".uppercase())
		capture("app-search")

		press(KEYCODE_DPAD_RIGHT)
		assertEquals("top-result:play", focused)
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitFor("the favorite to reach the server") { jellyfin.watched[jellyfin.userA.id to id(3004)]?.isFavorite == true }
		waitForText("Remove from favorites")

		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		val card = focused
		assertTrue("$card", card!!.startsWith("row-matches:"))
		capture("app-search-results")
		press(KEYCODE_DPAD_CENTER)
		waitFor("the page of the title") { focused != card }
		press(KEYCODE_BACK)
		waitForFocus(card)
		capture("app-search-restored")
		waitForText("Search again for mer")
	}

	/** Plays the best match, a series, in another app, and returns the episode that starts. */
	private fun playSeries(): String {
		koin<UserPreferences>()[UserPreferences.useExternalPlayer] = true
		openSearch()
		type("mer")
		waitForText("TV show · From library".uppercase())
		press(KEYCODE_DPAD_RIGHT)
		assertEquals("top-result:play", focused)
		press(KEYCODE_DPAD_CENTER)
		waitFor("the player") { nextActivity == ExternalPlayerActivity::class.java.name }
		return koin<VideoQueueManager>().getCurrentVideoQueue().first().run { "S${parentIndexNumber}E$indexNumber" }
	}

	@Test
	fun aSeriesGoesOnWhereTheProfileStopped() {
		jellyfin.nextUp = jellyfin.library.episodes.filter { it.seriesId == id(3004) && it.parentIndexNumber == 2 && it.indexNumber == 3 }.map { it.id }
		assertEquals("S2E3", playSeries())
	}

	@Test
	fun aSeriesThatWasWatchedBeginsAgainWithoutItsSpecials() {
		val episodes = jellyfin.library.episodes
		// The server sorts them by number, and specials are season 0.
		episodes.add(0, episodes.first { it.seriesId == id(3004) }.copy(id = id(9000), parentIndexNumber = 0))
		assertEquals("S1E1", playSeries())
	}

	@Test
	fun aPersonIsFoundByName() {
		openSearch()
		type("iris")
		waitForText("Person · From library".uppercase())
		capture("app-search-person")
		assertTrue(jellyfin.requests.any { "searchTerm=iris" in it && "includeItemTypes=Person" in it })
	}
}
