package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.test.onAllNodesWithText
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.userData
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.ExternalPlayerActivity
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ItemFlowTest : AppTest() {
	/** Playback leaves the app, so what it was asked to play can be read here. */
	private fun useExternalPlayer() {
		koin<UserPreferences>()[UserPreferences.useExternalPlayer] = true
	}

	private val queue get() = koin<VideoQueueManager>().getCurrentVideoQueue().map { it.id }

	/** Opens Home with focus on the newest movie. */
	private fun openHome() {
		openApp()
		waitForFocus("row-latest-${jellyfin.library.movieLibrary.id}:${jellyfin.library.movies.first().id}")
	}

	private fun open(route: Route) {
		openApp()
		waitForText("Recently added Movies")
		onActivity { koin<NavigationRepository>().navigate(CrackflixFragment.destination(route)) }
	}

	private fun waitForPlayer() = waitFor("the player") { nextActivity == ExternalPlayerActivity::class.java.name }

	private fun waitForRequest(request: String) = waitFor(request) { jellyfin.requests.any { it.startsWith(request) } }

	@Test
	fun aMovieOpensFromHomeAndPlaysTheChosenVersion() {
		val movie = jellyfin.library.movies.first().id
		jellyfin.watched[jellyfin.userA.id to movie] = userData(position = 30 * TicksPerMinute)
		openHome()
		useExternalPlayer()
		press(KEYCODE_DPAD_CENTER)
		waitForText("Resume · 1h 02m left")
		waitForText("DIRECT PLAY")
		assertEquals("actions:play", focused)
		capture("app-item-movie")

		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
		assertEquals("row-similar:${jellyfin.library.movies[3].id}", focused)
		capture("app-item-movie-similar")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_UP)
		repeat(6) { press(KEYCODE_DPAD_RIGHT) }
		assertEquals("panel:versions", focused)
		press(KEYCODE_DPAD_CENTER)
		capture("app-item-movie-versions")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_CENTER)
		waitForText("4K HDR10")
		capture("app-item-movie-other-version")

		repeat(6) { press(KEYCODE_DPAD_LEFT) }
		assertEquals("actions:play", focused)
		press(KEYCODE_DPAD_CENTER)
		waitForPlayer()
		assertEquals(listOf(id(1900)), queue)
	}

	@Test
	fun aMovieIsMarkedAddedToAPlaylistAndDeleted() {
		val movie = jellyfin.library.movies[4]
		jellyfin.deletable += movie.id
		openHome()
		repeat(4) { press(KEYCODE_DPAD_RIGHT) }
		press(KEYCODE_DPAD_CENTER)
		waitForText("Play")
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForRequest("POST /UserPlayedItems/${movie.id}")
		waitForRequest("POST /UserFavoriteItems/${movie.id}")

		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Friday night")
		assertTrue(compose.onAllNodesWithText("Somebody else’s").fetchSemanticsNodes().isEmpty())
		capture("app-item-playlists")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		waitForRequest("POST /Playlists/${id(700)}/Items?ids=${movie.id}")
		waitForText("Added to Friday night")
		capture("app-item-movie-changed")

		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		capture("app-item-menu")
		press(KEYCODE_DPAD_CENTER)
		capture("app-item-delete")
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("${movie.name} was deleted")
		waitForText("Recently added Movies")
		capture("app-item-deleted")
		waitFor("Home without the movie") { compose.onAllNodesWithText(movie.name!!).fetchSemanticsNodes().isEmpty() }
		assertEquals(1, jellyfin.requests.count { it == "DELETE /Items/${movie.id}" })
	}

	@Test
	fun aSeriesLeadsToItsEpisodesAndBack() {
		val series = jellyfin.library.series.first()
		val next = jellyfin.library.episodes.first { it.seriesId == series.id && it.parentIndexNumber == 2 && it.indexNumber == 3 }
		jellyfin.library.episodes.filter { it.seriesId == series.id && it.isBefore(next) }
			.forEach { jellyfin.watched[jellyfin.userA.id to it.id] = userData(played = true) }
		jellyfin.nextUp = listOf(next.id)
		jellyfin.watched[jellyfin.userA.id to next.id] = userData(position = 20 * TicksPerMinute)
		open(Route.Item(series.id, BaseItemKind.SERIES))
		waitForText("Resume S2 E3 · 27m left")
		assertEquals("actions:play", focused)
		waitForText(next.name!!)
		capture("app-item-series")

		press(KEYCODE_DPAD_DOWN)
		assertEquals("seasons:${next.seasonId}", focused)
		press(KEYCODE_DPAD_DOWN)
		assertEquals("episodes:${next.id}", focused)
		capture("app-item-series-episodes")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_CENTER)
		waitForRequest("GET /Shows/${series.id}/Episodes?fields=Overview&fields=PrimaryImageAspectRatio&seasonId=${id(4003)}")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		val episode = "episodes:${id(5042)}"
		assertEquals(episode, focused)

		longPress(KEYCODE_DPAD_CENTER)
		waitForText("Play episode")
		waitForText("DIRECT PLAY")
		capture("app-item-episode")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
		capture("app-item-episode-season")
		press(KEYCODE_BACK)
		waitForFocus(episode)

		useExternalPlayer()
		press(KEYCODE_DPAD_CENTER)
		waitForPlayer()
		assertEquals(id(5042), queue.first())
	}

	@Test
	fun aPersonOpensFromTheCast() {
		deployment = Deployment(seerrUrl = "https://requests.example.org")
		jellyfin.library.people.replaceAll { it.copy(providerIds = mapOf("Tmdb" to "77")) }
		open(Route.Item(jellyfin.library.movies.first().id, BaseItemKind.MOVIE))
		waitForText("Play")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		val card = focused
		press(KEYCODE_DPAD_CENTER)
		waitForText("Tomas Reyes")
		waitFor("focus in the titles") { focused.orEmpty().startsWith("row-movies") }
		capture("app-item-person")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
		capture("app-item-person-episodes")
		press(KEYCODE_BACK)
		waitForFocus(card!!)
	}

	@Test
	fun aCollectionShowsItsTitles() {
		open(Route.Item(id(600)))
		waitForText("Play all")
		capture("app-item-collection")
	}

	@Test
	fun extrasPlayFromThePageOfTheirTitle() {
		val movie = jellyfin.library.movies.first()
		val extra = item(1950, BaseItemKind.VIDEO, "Building the lighthouse")
			.copy(mediaType = MediaType.VIDEO, runTimeTicks = 6 * TicksPerMinute, isFolder = false)
		jellyfin.library.extras[movie.id] = listOf(extra)
		openHome()
		press(KEYCODE_DPAD_CENTER)
		waitForText("Extras")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
		assertEquals("row-extras:${extra.id}", focused)
		capture("app-item-extras")
		useExternalPlayer()
		press(KEYCODE_DPAD_CENTER)
		waitForPlayer()
		assertEquals(listOf(extra.id), queue)
	}

	@Test
	fun aProfileThatWasSignedOutCanSignInAgain() {
		openHome()
		jellyfin.signedOut += jellyfin.userA.id
		press(KEYCODE_DPAD_CENTER)
		waitForText("Signed out")
		press(KEYCODE_DPAD_CENTER)
		waitFor("the profile picker") { nextActivity == StartupActivity::class.java.name }
	}

	/** The search of the television finds more than there are pages for. */
	@Test
	fun backLeadsToHomeFromSomethingTheTelevisionFound() {
		val video = item(900, BaseItemKind.VIDEO, "Birthday 2019")
			.copy(mediaType = MediaType.VIDEO, runTimeTicks = 5 * TicksPerMinute, isFolder = false, userData = userData())
		jellyfin.library.extras[video.id] = listOf(video)
		store(jellyfin.userA)
		signIn(jellyfin.userA)
		// What the start activity does with it.
		koin<NavigationRepository>().reset(Destinations.itemDetails(video.id), clearHistory = true)
		launch<MainActivity>()
		waitFor("the original page") { koin<NavigationRepository>().canGoBack }
		settle(2_000)
		press(KEYCODE_BACK)
		waitFor("Home") { focused?.startsWith("row-latest-") == true }
	}

	@Test
	fun aPageThatFailsCanBeTriedAgain() {
		val movie = jellyfin.library.movies.first().id
		openHome()
		jellyfin.isOffline = true
		press(KEYCODE_DPAD_CENTER)
		waitForText("Can't reach your server")
		capture("app-item-offline")
		jellyfin.isOffline = false
		press(KEYCODE_DPAD_CENTER)
		waitForText("Play")
		assertTrue(jellyfin.requests.any { it.startsWith("GET /Items/$movie") })

		jellyfin.library.movies.removeAt(1)
		press(KEYCODE_BACK, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Go back")
		capture("app-item-removed")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Recently added Movies")
	}
}

private fun BaseItemDto.isBefore(other: BaseItemDto) =
	compareValuesBy(this, other, { it.parentIndexNumber }, { it.indexNumber }) < 0
