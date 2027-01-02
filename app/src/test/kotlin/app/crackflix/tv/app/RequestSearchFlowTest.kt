package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.test.hasText
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import app.crackflix.tv.id
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.CrackflixNavigator
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Both search pages of the app with a request server, used with the remote. */
class RequestSearchFlowTest : AppTest() {
	@Before
	fun setUp() = setUpRequests()

	private val navigator: CrackflixNavigator
		get() {
			lateinit var navigator: CrackflixNavigator
			onActivity { activity ->
				val fragment = (activity as FragmentActivity).supportFragmentManager.fragments.filterIsInstance<CrackflixFragment>().last()
				navigator = ViewModelProvider(fragment)[CrackflixNavigator::class.java]
			}
			return navigator
		}

	private val searches get() = seerr.calls.filter { it.path == "search" }

	private fun connect() {
		val client = koin<RequestServer>().client!!
		runBlocking {
			client.connect()
			check(client.link(client.offerLink()!!) is LinkResult.Linked)
		}
	}

	private fun openAppAtHome() {
		openApp()
		waitFor("the first card") { focused?.startsWith("row-") == true }
	}

	private fun openPage(route: Route) {
		val navigator = navigator
		onActivity { navigator.open(route) }
		settle()
	}

	/** Moves from the keys to what was found. */
	private fun goToResults() {
		repeat(6) { if (focused?.startsWith("content:") == true) press(KEYCODE_DPAD_RIGHT) }
	}

	private fun waitForRoute(route: Route) = waitFor("$route") { navigator.current.route == route }

	@Test
	fun aTitleIsFoundOnTheRequestServerAndAskedFor() {
		seerr.addRequest(RequestAccounts[1], "movie", 502)
		seerr.download(seerr.addRequest(RequestAccounts[1], "movie", 504), progress = 0.4)
		seerr.addToLibrary("tv", 602, id(3002).toString(), seasons = listOf(1))
		openAppAtHome()
		connect()
		openPage(Route.SeerrSearch())
		waitForFocus("content:A")
		capture("app-seerr-search-empty")
		assertEquals(emptyList<Any>(), searches)

		type("n")
		waitForText("Salt & Iron")
		waitForText("Movie · From TMDB".uppercase())
		waitForText("Request")
		capture("app-seerr-search-results")

		goToResults()
		assertEquals("top-result:request", focused)
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		val card = focused
		assertTrue("$card", card!!.startsWith("row-titles:"))
		capture("app-seerr-search-row")
		press(KEYCODE_DPAD_DOWN)
		assertTrue("$focused", focused!!.startsWith("row-people:"))
		capture("app-seerr-search-people")
		press(KEYCODE_DPAD_CENTER)
		waitFor("the page of a person") { navigator.current.route is Route.SeerrPerson }
		press(KEYCODE_BACK)
		waitFor("the same person") { focused?.startsWith("row-people:") == true }

		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_UP)
		assertEquals("top-result:request", focused)
		press(KEYCODE_DPAD_CENTER)
		waitForRoute(Route.SeerrTitle(isMovie = true, 501, asks = true))
		// The page opens with its request menu.
		waitForFocus("buttons:confirm")
		press(KEYCODE_BACK)
		waitForFocus("actions:request")
		press(KEYCODE_BACK)
		waitForFocus("top-result:request")
		waitForText("Search again for n")
		capture("app-seerr-search-restored")
		assertEquals("Looking is not asking", emptyList<Any>(), seerr.writes)

		// It is asked for on that page, and the button is gone when the user comes back.
		press(KEYCODE_DPAD_CENTER)
		waitForRoute(Route.SeerrTitle(isMovie = true, 501, asks = true))
		waitForFocus("buttons:confirm")
		seerr.addRequest(RequestAccounts[0], "movie", 501)
		koin<RequestServer>().onChange()
		// There is nothing left to ask for, so the menu closes.
		waitForFocus("actions:status")
		press(KEYCODE_BACK)
		waitForText("Requested")
		waitForFocus("top-result:details")
		capture("app-seerr-search-requested")

		// BACK returns to the keyboard with the query intact, then to the page that opened it.
		press(KEYCODE_BACK)
		assertTrue("$focused", focused?.startsWith("content:") == true)
		waitForText("Search again for n")
		press(KEYCODE_BACK)
		waitForRoute(Route.Home)
	}

	@Test
	fun theTabsOpenTheSection() {
		openAppAtHome()
		connect()
		openPage(Route.SeerrSearch("ilse"))
		waitForText("Person · From TMDB".uppercase())
		capture("app-seerr-search-person")
		goToResults()
		press(KEYCODE_DPAD_UP)
		assertTrue("$focused", focused!!.startsWith("tabs:"))
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitFor("another tab") { (navigator.current.route as? Route.Seerr)?.tab == SeerrTab.Discover }
	}

	@Test
	fun withoutAConnectionThePageLeadsToTheSection() {
		openAppAtHome()
		openPage(Route.SeerrSearch("salt"))
		waitForRoute(Route.Seerr())
		assertEquals(listOf(Route.Home, Route.Seerr()), navigator.entries.map { it.route })
		assertEquals(emptyList<Any>(), searches)
	}

	@Test
	fun aLostConnectionIsExplainedAndTheTextStays() {
		openAppAtHome()
		connect()
		seerr.failNext("search", Fault.NoConnection)
		openPage(Route.SeerrSearch("night"))
		waitForText("Can't reach Seerr")
		capture("app-seerr-search-offline")
		goToResults()
		press(KEYCODE_DPAD_CENTER)
		waitForText("Nightjar")
		assertEquals(Route.SeerrSearch("night"), navigator.current.route)
	}

	@Test
	fun theLibrarySearchAlsoShowsWhatCanBeAskedFor() {
		openAppAtHome()
		connect()
		openPage(Route.Search())
		waitForFocus("content:A")
		type("salt")
		waitFor("the request server to answer") { searches.any { it.query["query"] == "salt" } }
		waitFor("the end of the search") { compose.onAllNodes(hasText("Searching", ignoreCase = true)).fetchSemanticsNodes().isEmpty() }
		waitForText("Not in the library")
		capture("app-search-with-requests")
		goToResults()
		assertEquals("top-result:play", focused)
		press(KEYCODE_DPAD_DOWN)
		capture("app-search-with-requests-row")
		press(KEYCODE_DPAD_CENTER)
		waitForRoute(Route.SeerrTitle(isMovie = true, 501))
		press(KEYCODE_BACK)
		waitFor("the same card") { focused?.startsWith("row-requests:") == true }
		assertEquals(emptyList<Any>(), seerr.writes)
	}

	@Test
	fun aTitleThatTheLibraryLacksCanBeTheBestMatch() {
		openAppAtHome()
		connect()
		openPage(Route.Search("lamplighter"))
		waitForText("Movie · From Seerr".uppercase())
		waitForText("Request")
		capture("app-search-only-requests")
	}

	@Test
	fun aProfileThatIsNotConnectedSearchesItsLibraryOnly() {
		openAppAtHome()
		openPage(Route.Search())
		waitForFocus("content:A")
		type("night")
		waitForText("Matches")
		settle(3000)
		capture("app-search-not-connected")
		assertEquals(emptyList<Any>(), searches)
		// One look at whether there is a server. Without a session of this profile there is nothing more to ask.
		assertEquals(listOf("settings/public"), seerr.calls.map { it.path })
	}
}
