package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.test.hasText
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import java.net.ConnectException
import kotlinx.coroutines.runBlocking
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.sdk.model.api.UserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch

/** The section of the request server with the remote, from the question whose requests these are to the titles behind it. */
class RequestSectionFlowTest : PlayerTest() {
	private val client get() = koin<RequestServer>().client!!

	@Before
	fun setUp() = setUpRequests()

	private fun isOnScreen(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

	/** Opens Home and the section from the rail. */
	private fun openSection(user: UserDto = jellyfin.userA) {
		openApp(user)
		waitForText("Recently added Movies")
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_BACK)
		repeat(3) { press(KEYCODE_DPAD_DOWN) }
		assertEquals("rail:Seerr", focused)
		press(KEYCODE_DPAD_CENTER)
	}

	private fun open(route: Route) = onActivity { koin<NavigationRepository>().navigate(CrackflixFragment.destination(route)) }

	/** Answers the question with yes and goes on to the titles. */
	private fun connect(name: String) {
		answerWith("content:connect")
		waitForText("$name is connected")
		answerWith("content:continue")
		waitForText("Trending this week")
		waitFor("the first title") { focused?.startsWith("row-trending:") == true }
	}

	/** Opens the app for a profile that is connected already. */
	private fun openConnected() {
		openApp()
		waitForText("Recently added Movies")
		val result = runBlocking {
			client.connect()
			client.link(client.offerLink()!!)
		}
		assertTrue("$result", result is LinkResult.Linked)
	}

	/** Offline for so long that nobody asks any more, but not until the screensaver starts. Each answer takes a moment of real time. */
	private fun restUntilNobodyAsks() = repeat(20) {
		settle(10_000)
		Thread.sleep(20)
	}

	/** Presses [key] until focus stays where it is, also after what is still loading has had time to arrive. */
	private fun walkToTheEnd(key: Int): String? {
		do {
			val before = focused
			repeat(5) {
				press(key)
				Thread.sleep(20)
			}
		} while (focused != before)
		return focused
	}

	@Test
	fun aGridWithAHoleCanBeLeftAndFillsItself() {
		seerr.fillCatalog(200)
		openConnected()
		open(Route.Seerr(SeerrTab.Movies))
		waitFor("the grid") { focused?.startsWith("content:") == true }
		seerr.beforeCall = { if (it.path == "discover/movies" && it.query["page"].orEmpty().toInt() >= 4) throw ConnectException("off") }
		val edge = walkToTheEnd(KEYCODE_DPAD_DOWN)
		press(KEYCODE_DPAD_UP)
		assertNotEquals(edge, focused)
		press(KEYCODE_DPAD_DOWN)
		assertEquals(edge, focused)

		// A press is enough then.
		restUntilNobodyAsks()
		seerr.beforeCall = {}
		press(KEYCODE_DPAD_DOWN)
		waitFor("the next row") { focused != edge && focused?.startsWith("content:") == true }

		seerr.beforeCall = { if (it.path == "discover/movies") throw ConnectException("off") }
		val end = walkToTheEnd(KEYCODE_DPAD_DOWN)
		seerr.beforeCall = {}
		settle(70_000)
		waitFor("the row somebody waits for") { focused != end }
	}

	@Test
	fun aRowThatCouldNotGrowGoesOnOnceTheNetworkIsBack() {
		seerr.fillCatalog(200)
		openConnected()
		open(Route.Seerr())
		waitFor("the first row") { focused?.startsWith("row-") == true }
		seerr.beforeCall = { if (it.path.startsWith("discover")) throw ConnectException("off") }
		val end = walkToTheEnd(KEYCODE_DPAD_RIGHT)
		restUntilNobodyAsks()
		seerr.beforeCall = {}
		press(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_RIGHT)
		assertEquals(end, focused)
		waitFor("the next title") {
			press(KEYCODE_DPAD_RIGHT)
			focused != end
		}
	}

	@Test
	fun aProfileConnectsAndFindsATitle() {
		openSection()
		waitForText("Requests you make on this TV will be in Anna’s name.")
		capture("app-requests-question")
		assertTrue("Nobody is connected without a yes", seerr.openSessions.isEmpty() && jellyfin.approvedCodes.isEmpty())

		val answer = CountDownLatch(1)
		seerr.beforeAnswer = { if (it.path.endsWith("/check")) answer.await() }
		answerWith("content:connect")
		waitForText("Connecting Anna")
		capture("app-requests-connecting")
		answer.countDown()
		waitForText("Anna is connected")
		capture("app-requests-connected")
		assertEquals(listOf(RequestAccounts[0]), seerr.openSessions)
		answerWith("content:continue")

		waitForText("Trending this week")
		waitFor("the first title") { focused?.startsWith("row-trending:") == true }
		// The details of the pill follow after a rest.
		settle(1_500)
		capture("app-requests-discover")
		repeat(4) { press(KEYCODE_DPAD_DOWN) }
		waitFor("the last row") { focused == "row-upcoming-shows:tv/603" }
		capture("app-requests-discover-end")
		repeat(5) { press(KEYCODE_DPAD_UP) }
		assertEquals("tabs:Discover", focused)

		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Orbit Nine")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		settle(1_500)
		capture("app-requests-movies")
		val card = focused
		assertTrue("$card", card!!.startsWith("content:movie/"))
		press(KEYCODE_DPAD_CENTER)
		waitFor("the page of the title") { !isOnScreen("Search Seerr") }
		press(KEYCODE_BACK)
		waitForFocus(card)
		assertTrue(isOnScreen("Orbit Nine"))
		press(KEYCODE_DPAD_UP)
		repeat(5) { if (focused != "toolbar:filter") press(KEYCODE_DPAD_RIGHT) }
		press(KEYCODE_DPAD_CENTER)
		waitForText("Original language")
		capture("app-requests-movies-filter")
		assertEquals("Looking around asks for nothing", emptyList<Any>(), seerr.writes)
	}

	@Test
	fun theNextProfileOnThisTvIsAskedForItself() {
		seerr.addRequest(RequestAccounts[0], "movie", 502)
		seerr.addRequest(RequestAccounts[1], "tv", 602, listOf(1))
		openSection()
		connect("Anna")

		openSection(jellyfin.userB)
		waitForText("Requests you make on this TV will be in Bram’s name.")
		assertFalse(isOnScreen("Trending this week"))
		connect("Bram")
		press(KEYCODE_DPAD_UP)
		repeat(3) { press(KEYCODE_DPAD_RIGHT) }
		press(KEYCODE_DPAD_CENTER)
		waitForText("The Quiet Exchange")
		assertFalse(isOnScreen("Nightjar"))
		assertEquals(listOf(jellyfin.userA.id, jellyfin.userB.id), jellyfin.approvedCodes.map { it.second })

		// Anna is still connected when she comes back.
		openSection()
		waitForText("Trending this week")
		assertEquals(2, jellyfin.approvedCodes.size)
	}

	@Test
	fun myRequestsSayHowFarTheyAre() {
		val account = RequestAccounts[0]
		seerr.setAccount(seerr.account(account)!!.copy(movieLimit = 5, seasonLimit = 4))
		seerr.addRequest(account, "movie", 503).also(seerr::complete)
		seerr.addRequest(account, "movie", 504).also { seerr.download(it, .42) }
		seerr.addRequest(account, "movie", 505).also(seerr::decline)
		seerr.addRequest(account, "tv", 602, listOf(1)).also(seerr::approve)
		seerr.addRequest(account, "movie", 502)
		openConnected()
		open(Route.Seerr(SeerrTab.Requests))
		waitForText("Nightjar")
		waitForText("A sound engineer records something in the forest that answers back.")
		capture("app-requests-mine")

		repeat(3) { press(KEYCODE_DPAD_UP) }
		assertEquals("tabs:Requests", focused)
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Show requests")
		capture("app-requests-mine-filter")
		repeat(3) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
		waitFor("only the download") { isOnScreen("Orbit Nine") && !isOnScreen("Nightjar") }
		capture("app-requests-mine-downloading")
	}

	@Test
	fun aPersonHasEverythingTheyWerePartOf() {
		seerr.addToLibrary("movie", 503, jellyfin.library.movies.first().id.toString())
		openConnected()
		open(Route.SeerrPerson(9001))
		waitForText("Ilse Varga")
		waitFor("a title") { focused?.startsWith("content:") == true }
		settle(1_500)
		capture("app-requests-person")
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("actions:request")
		press(KEYCODE_BACK)
		waitFor("the same title again") { focused?.startsWith("content:") == true }
		assertTrue(isOnScreen("Ilse Varga was invented for this catalogue."))
	}

	@Test
	fun aPersonLeadsToTheQuestionWhenNobodyIsConnected() {
		openApp()
		waitForText("Recently added Movies")
		open(Route.SeerrPerson(9001))
		waitForFocus("content:connect")
	}

	@Test
	fun settingsShowTheServerAndDisconnectTheProfile() {
		seerr.setAccount(seerr.account(RequestAccounts[0])!!.copy(movieLimit = 5))
		openConnected()
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_BACK)
		repeat(6) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("sections:Appearance")
		repeat(4) { press(KEYCODE_DPAD_DOWN) }
		waitForText("NAME")
		waitForText(RequestAddress)
		waitForText("SEERR")
		waitForText("3.4.0")
		waitForText("ANSWERS IN")
		capture("app-requests-settings")

		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_DOWN)
		assertEquals("pane:disconnect-requests", focused)
		press(KEYCODE_DPAD_CENTER)
		waitForText("Disconnect this profile?")
		capture("app-requests-settings-disconnect")
		// The dialog starts on the safe answer.
		press(KEYCODE_DPAD_CENTER)
		assertTrue(client.state.value is SeerrState.Linked)
		press(KEYCODE_DPAD_CENTER)
		waitForText("Disconnect this profile?")
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Connect this profile")
		waitFor("the session to end") { seerr.openSessions.isEmpty() }
		capture("app-requests-settings-disconnected")

		if (focused == "pane:check-requests") press(KEYCODE_DPAD_DOWN)
		assertEquals("pane:connect-requests", focused)
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("content:connect")
		assertEquals(1, jellyfin.approvedCodes.size)
	}

	@Test
	fun aClosedGateLeavesTheLibraryAlone() {
		seerr.gateCookie = "closed"
		openSection()
		waitForText("Requests don’t let this TV in yet")
		capture("app-requests-gate")
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("content:check")

		press(KEYCODE_BACK, KEYCODE_DPAD_UP, KEYCODE_DPAD_UP, KEYCODE_DPAD_UP)
		assertEquals("rail:Home", focused)
		press(KEYCODE_DPAD_CENTER)
		val movie = jellyfin.library.movies.first()
		waitForFocus("row-latest-${jellyfin.library.movieLibrary.id}:${movie.id}")
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("actions:play")
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(movie)
	}

	@Test
	fun withoutANetworkTheTitlesComeOnceItIsBack() {
		openConnected()
		repeat(3) { seerr.failNext("discover", Fault.NoConnection) }
		open(Route.Seerr())
		waitForText("Can't reach Seerr")
		capture("app-requests-offline")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Trending this week")
	}

	@Test
	fun leavingWhileConnectingConnectsNobody() {
		val answer = CountDownLatch(1)
		seerr.beforeAnswer = { if (it.path.endsWith("/check")) answer.await() }
		openSection()
		answerWith("content:connect")
		waitForText("Connecting Anna")
		press(KEYCODE_BACK)
		waitForFocus("content:connect")
		answer.countDown()
		settle(3_000)
		assertTrue("${client.state.value}", client.state.value is SeerrState.NotLinked)
		assertEquals(emptyList<Int>(), seerr.openSessions)

		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("Recently added Movies")
	}
}
