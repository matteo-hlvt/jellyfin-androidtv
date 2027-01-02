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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowseFlowTest : AppTest() {
	/** From the first row of Home to the page [steps] below it in the rail. */
	private fun openFromRail(steps: Int) {
		openApp()
		waitForText("Recently added Movies")
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_BACK)
		repeat(steps) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
	}

	@Test
	fun leftOpensTheRailAndMovingSwitchesTheVisibleLibrary() {
		openApp()
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_DOWN)
		waitForText("Top rated unwatched")
		assertEquals("rail:Movies", focused)
		press(KEYCODE_DPAD_DOWN)
		waitForText("Top rated series")
		assertEquals("rail:Shows", focused)
		press(KEYCODE_DPAD_RIGHT)
		assertTrue("$focused", focused?.startsWith("row-") == true)
		press(KEYCODE_DPAD_LEFT)
		assertEquals("rail:Shows", focused)
	}

	@Test
	fun moviesShowWhatToWatchNextAndEverythingElse() {
		jellyfin.resume = listOf(id(1001), id(1004))
		jellyfin.watched[jellyfin.userA.id to id(1001)] = userData(position = 30 * TicksPerMinute)
		jellyfin.watched[jellyfin.userA.id to id(1002)] = userData(played = true)
		openFromRail(1)
		waitForText("Top rated unwatched")
		waitForText("Because you watched The Quiet Meridian")
		capture("app-movies-recommended")
		assertEquals("row-next:${id(1001)}", focused)

		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("12 Winters")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		// The quick jump arrives after the titles.
		waitForText("#")
		capture("app-movies-library")
	}

	@Test
	fun recommendationsKeepTheirPlaceWhenATitleWasMarkedAsWatched() {
		(1000..1003).forEach { jellyfin.watched[jellyfin.userA.id to id(it)] = userData(played = true) }
		openFromRail(1)
		waitForText("Because you watched ${jellyfin.library.movies.first().name}")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		val card = focused!!
		assertTrue(card, card.startsWith("row-because-"))
		press(KEYCODE_DPAD_CENTER)
		waitForText("Play")
		jellyfin.recommendationOffset = 2
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitFor("the mark to reach the server") { jellyfin.requests.any { "/UserPlayedItems/" in it } }
		press(KEYCODE_BACK)
		settle(3_000)
		assertEquals(card, focused)
	}

	@Test
	fun aGenreOpensItsMoviesAndBackReturnsToIt() {
		openFromRail(1)
		waitForText("Top rated unwatched")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Science Fiction")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		settle(1_500)
		capture("app-movies-genres")
		val genre = focused

		press(KEYCODE_DPAD_CENTER)
		waitForText("Crime movies")
		settle(1_500)
		capture("app-movies-genre")
		press(KEYCODE_BACK)
		waitFor("the genre it was opened from") { focused == genre }
	}

	@Test
	fun aLongPressChangesWhatTheProfileThinksOfASeries() {
		openFromRail(2)
		waitForText("Top rated series")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Brightwater")
		press(KEYCODE_DPAD_DOWN)
		capture("app-shows-library")
		longPress(KEYCODE_DPAD_CENTER)
		waitForText("Add to favorites")
		capture("app-item-menu")
		repeat(3) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
		waitForText("Added to favorites")
		assertTrue(jellyfin.watched.getValue(jellyfin.userA.id to id(3009)).isFavorite)
	}

	@Test
	fun favoritesHaveATabForEachKind() {
		listOf(1000, 1003, 3000, 5001, 300, 302).forEach { jellyfin.watched[jellyfin.userA.id to id(it)] = userData(favorite = true) }
		openFromRail(5)
		waitForText("Glasshouse")
		settle(1_500)
		capture("app-favorites-movies")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Nightjar · S01 E01")
		press(KEYCODE_DPAD_DOWN)
		settle(1_500)
		capture("app-favorites-episodes")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Iris Halloran")
		press(KEYCODE_DPAD_DOWN)
		waitForText("60 titles")
		capture("app-favorites-people")
	}
}
