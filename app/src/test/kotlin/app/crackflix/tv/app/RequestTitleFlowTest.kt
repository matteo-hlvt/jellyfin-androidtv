package app.crackflix.tv.app

import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.test.onAllNodesWithText
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.getOrNull
import kotlinx.coroutines.runBlocking
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.UserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.Shadows.shadowOf

/** Asking for a movie and for seasons of a series, and what the pages of the library say about the request server. */
class RequestTitleFlowTest : AppTest() {
	private val movie = Route.SeerrTitle(isMovie = true, 501)
	private val series = Route.SeerrTitle(isMovie = false, 501)

	@Before
	fun setUp() = setUpRequests()

	/** Opens the app with the account of [user] connected. */
	private fun openConnected(user: UserDto) {
		openApp(user)
		waitForText("Recently added Movies")
		val client = koin<RequestServer>().client!!
		runBlocking {
			client.connect()
			check(client.link(client.offerLink()!!) is LinkResult.Linked)
		}
	}

	private fun open(route: Route) = onActivity { koin<NavigationRepository>().navigate(CrackflixFragment.destination(route)) }

	/** The last request of whoever is connected. */
	private fun latestRequest(): Int =
		runBlocking { koin<RequestServer>().client!!.requests.mine().getOrNull() }!!.items.first().id

	/** An app that shows trailers. */
	private fun installYouTube() {
		val filter = IntentFilter(Intent.ACTION_VIEW).apply {
			addCategory(Intent.CATEGORY_DEFAULT)
			addDataScheme("https")
			addDataAuthority("youtube.com", null)
		}
		val app = ComponentName("com.example.trailers", "Player")
		shadowOf(application.packageManager).run {
			addActivityIfNotPresent(app)
			addIntentFilterForActivity(app, filter)
		}
	}

	private fun isShown(text: String) = compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

	@Test
	fun aMovieIsRequestedByAnnaAndSeasonsByBram() {
		installYouTube()
		openConnected(jellyfin.userA)
		open(movie)
		waitForFocus("actions:request")
		capture("app-request-movie")
		press(KEYCODE_DPAD_CENTER)
		waitForText("NEEDS APPROVAL · BACK TO CANCEL")
		assertEquals("buttons:confirm", focused)
		capture("app-request-menu")
		answerWith("buttons:confirm")
		waitForText("Requested Salt & Iron")
		waitForFocus("actions:status")
		capture("app-request-requested")
		assertEquals(listOf(RequestAccounts[0]), seerr.writes.map { it.accountId })

		seerr.download(latestRequest(), progress = .62)
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		press(KEYCODE_BACK)

		openConnected(jellyfin.userB)
		open(movie)
		waitForText("DOWNLOADING")
		assertTrue("Nobody is named", !isShown("You · Just now") && !isShown("Anna"))
		capture("app-request-underway-other")
		open(series)
		waitForFocus("actions:request")
		capture("app-request-series")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Request 3 seasons")
		capture("app-request-seasons")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		waitForText("Request 1 season")
		repeat(4) { press(KEYCODE_DPAD_DOWN) }
		answerWith("buttons:confirm")
		waitForText("Requested Northwind County")
		assertEquals(RequestAccounts, seerr.writes.map { it.accountId })
		assertEquals("""{"mediaType":"tv","mediaId":501,"is4k":false,"seasons":[3]}""", seerr.writes.last().body)
		waitForText("Waiting for approval")
		capture("app-request-series-requested")
	}

	@Test
	fun aDownloadIsFollowedAndAWaitingRequestTakenBack() {
		seerr.setAccount(
			FakeAccount(
				RequestAccounts[0], jellyfin.userA.id.toString().replace("-", ""), "anna_h",
				permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_ADVANCED, movieLimit = 5,
			),
		)
		openConnected(jellyfin.userA)
		val request = seerr.addRequest(RequestAccounts[0], "movie", 501)
		seerr.download(request, progress = .62)
		open(movie)
		waitForFocus("actions:status")
		waitForText("62%")
		capture("app-request-underway")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Close")
		capture("app-request-status")
		press(KEYCODE_BACK)

		seerr.addRequest(RequestAccounts[0], "movie", 502)
		open(Route.SeerrTitle(isMovie = true, 502))
		waitForText("Nightjar")
		waitForFocus("actions:status")
		press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Request for Nightjar cancelled")
		waitForFocus("actions:request")
		assertEquals(listOf("DELETE" to RequestAccounts[0]), seerr.writes.map { it.method to it.accountId })

		// This time the page is opened to ask right away, and only once.
		open(Route.SeerrTitle(isMovie = true, 503, asks = true))
		waitForText("HD-1080p")
		capture("app-request-menu-options")
		press(KEYCODE_BACK)
		waitForFocus("actions:request")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		press(KEYCODE_BACK)
		settle(1_000)
		assertTrue("The menu stays closed", !isShown("HD-1080p"))
	}

	@Test
	fun theQuestionToConnectHasFocusWhenTheSessionEndsUnderTheMenu() {
		openConnected(jellyfin.userA)
		openInStack(movie)
		waitForFocus("actions:request")
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("buttons:confirm")
		seerr.expireSessions()
		answerWith("buttons:confirm")
		waitForFocus("content:connect")
		press(KEYCODE_DPAD_RIGHT)
		assertEquals("content:later", focused)
		assertEquals(emptyList<Any>(), seerr.writes)
	}

	@Test
	fun theSectionHasFocusWhenTheGateClosesUnderTheSeasons() {
		openConnected(jellyfin.userA)
		openInStack(series)
		waitForFocus("actions:request")
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("list:all")
		seerr.gateCookie = "closed"
		koin<RequestServer>().onChange()
		waitForFocus("content:check")
	}

	@Test
	fun theLibraryShowsWhatElseThereIsToProfilesThatAreConnected() {
		jellyfin.library.movies[0] = jellyfin.library.movies[0].copy(providerIds = mapOf("Tmdb" to "501"))
		jellyfin.library.series[0] = jellyfin.library.series[0].copy(providerIds = mapOf("Tmdb" to "501"))
		jellyfin.library.people[0] = jellyfin.library.people[0].copy(providerIds = mapOf("Tmdb" to "9001"))
		seerr.addToLibrary("movie", 501, jellyfin.library.movies[0].id.toString())
		seerr.addToLibrary("tv", 501, jellyfin.library.series[0].id.toString(), seasons = listOf(1, 2))
		seerr.addRequest(RequestAccounts[1], "movie", 502)

		openApp(jellyfin.userB)
		open(Route.Item(jellyfin.library.movies[0].id, BaseItemKind.MOVIE))
		waitForFocus("actions:play")
		repeat(4) { press(KEYCODE_DPAD_DOWN) }
		settle(1_000)
		assertTrue("The last row is on screen", isShown("More like this"))
		assertTrue("There is nothing to discover", !isShown("Discover"))

		openConnected(jellyfin.userA)
		open(Route.Item(jellyfin.library.movies[0].id, BaseItemKind.MOVIE))
		waitForFocus("actions:play")
		repeat(4) { press(KEYCODE_DPAD_DOWN) }
		waitForFocus("row-discover:movie/502")
		capture("app-request-library-movie")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Nightjar")

		open(Route.Item(jellyfin.library.people[0].id, BaseItemKind.PERSON))
		waitFor("the row to discover") {
			press(KEYCODE_DPAD_DOWN)
			focused?.startsWith("row-discover") == true
		}
		capture("app-request-library-person")

		open(movie)
		waitForFocus("actions:play")
		capture("app-request-available")

		open(Route.Item(jellyfin.library.series[0].id, BaseItemKind.SERIES))
		waitForFocus("actions:play")
		repeat(8) { if (focused != "actions:more") press(KEYCODE_DPAD_RIGHT) }
		press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN)
		capture("app-request-library-more")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Request 1 season")
		capture("app-request-more-seasons")
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_LEFT)
	}
}
