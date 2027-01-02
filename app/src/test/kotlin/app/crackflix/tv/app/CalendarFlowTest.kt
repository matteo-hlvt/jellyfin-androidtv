package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModelProvider
import app.crackflix.tv.calendar.day
import app.crackflix.tv.id
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.CrackflixNavigator
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.LinkResult
import kotlinx.coroutines.runBlocking
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.annotation.Config
import java.time.Clock
import java.time.Duration
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.concurrent.atomic.AtomicInteger

/** The calendar on Wednesday 27 May 2026 at ten to eight in the evening. */
@Config(qualifiers = "+en-rGB")
class CalendarFlowTest : AppTest() {
	private val now = LocalDateTime.of(2026, 5, 27, 19, 50).atZone(ZoneId.systemDefault()).toInstant()
	private val numbers = AtomicInteger(6000)

	@Before
	fun setUp() {
		loadKoinModules(module { single { Clock.offset(Clock.systemUTC(), Duration.between(Clock.systemUTC().instant(), now)) } })
		// Only what a test adds is on the calendar.
		jellyfin.library.episodes.replaceAll { it.copy(premiereDate = null) }
		jellyfin.library.movies.replaceAll { it.copy(premiereDate = null) }
	}

	/** Adds an episode of the third season of [series] that came or comes out on [date]. */
	private fun episode(series: Int, number: Int, name: String, date: LocalDateTime, isHere: Boolean = false, last: Int? = null): BaseItemDto {
		val season = jellyfin.library.episodes.filter { it.seriesId == id(3000 + series) }.last()
		val episode = season.copy(
			id = id(numbers.incrementAndGet()),
			name = name,
			indexNumber = number,
			indexNumberEnd = last,
			premiereDate = date,
			locationType = if (isHere) LocationType.FILE_SYSTEM else LocationType.VIRTUAL,
			overview = "The town wakes up to news nobody expected, and somebody has to answer for it.".takeIf { isHere },
			communityRating = 8.1f.takeIf { isHere },
		)
		jellyfin.library.episodes += episode
		return episode
	}

	private fun premiereOfMovie(index: Int, date: String) =
		jellyfin.library.movies.set(index, jellyfin.library.movies[index].copy(premiereDate = day(date)))

	/** Fills May and the first days of June. Returns an episode of 14 May that is missing. */
	private fun fillTheSpring(): BaseItemDto {
		episode(0, 9, "What the Tide Brought", day("2026-05-25"), isHere = true)
		episode(1, 9, "Common Ground", day("2026-05-26"))
		episode(0, 10, "The Second Key", LocalDateTime.of(2026, 5, 27, 21, 0))
		premiereOfMovie(0, "2026-05-27")
		episode(2, 9, "Ghost Notes", day("2026-05-28"))
		episode(3, 9, "Holding Pattern", day("2026-05-30"), last = 10)
		premiereOfMovie(13, "2026-05-30")
		episode(0, 11, "Embers", LocalDateTime.of(2026, 6, 3, 21, 0))
		episode(1, 10, "Landfall", day("2026-06-02"))
		episode(4, 9, "The Ledger", day("2026-05-04"), isHere = true)
		episode(4, 10, "Afterimage", day("2026-05-11"), isHere = true)
		premiereOfMovie(4, "2026-05-08")
		premiereOfMovie(7, "2026-05-14")
		return episode(5, 9, "Dead Reckoning", day("2026-05-14"))
	}

	/** Goes from Home to the calendar with the remote. */
	private fun openCalendar() {
		waitForText("Recently added Movies")
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_BACK)
		repeat(4) { press(KEYCODE_DPAD_DOWN) }
		assertEquals("rail:Calendar", focused)
		press(KEYCODE_DPAD_CENTER)
		waitForText("Calendar")
	}

	private fun pressUntil(tag: String, key: Int) {
		repeat(12) { if (focused != tag) press(key) }
		assertEquals(tag, focused)
	}

	private val page: Route
		get() {
			var route: Route? = null
			onActivity { activity ->
				val fragment = (activity as FragmentActivity).supportFragmentManager.fragments.filterIsInstance<CrackflixFragment>().last()
				route = ViewModelProvider(fragment)[CrackflixNavigator::class.java].current.route
			}
			return route!!
		}

	@Test
	fun theCalendarLeadsToReleasesAndBack() {
		val missing = fillTheSpring()
		setUpRequests()
		openApp()
		runBlocking {
			val client = koin<RequestServer>().client!!
			client.connect()
			assertTrue(client.link(client.offerLink()!!) is LinkResult.Linked)
		}
		val request = seerr.addRequest(RequestAccounts[0], "movie", 504)
		seerr.approve(request)
		seerr.download(request, .64)
		seerr.addRequest(RequestAccounts[1], "movie", 505)

		openCalendar()
		waitForText("8 RELEASES")
		waitForFocus("content:tonight")
		capture("app-calendar-week")
		val tonight = focused

		// To Friday, where the requested movie is.
		press(KEYCODE_DPAD_DOWN)
		pressUntil("days:movie/504", KEYCODE_DPAD_RIGHT)
		capture("app-calendar-week-request")
		press(KEYCODE_DPAD_CENTER)
		assertEquals(Route.SeerrTitle(isMovie = true, 504), page)
		press(KEYCODE_BACK)
		waitForFocus("days:movie/504")

		// The next week.
		pressUntil(tonight!!, KEYCODE_DPAD_UP)
		press(KEYCODE_DPAD_UP)
		pressUntil("toolbar:next", KEYCODE_DPAD_RIGHT)
		press(KEYCODE_DPAD_CENTER)
		waitForText("2 RELEASES")
		capture("app-calendar-next-week")

		// The month, with the days of its neighbours.
		press(KEYCODE_DPAD_UP)
		pressUntil("tabs:Week", KEYCODE_DPAD_LEFT)
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForText("JUNE 2026")
		press(KEYCODE_DPAD_RIGHT)
		pressUntil("toolbar:previous", KEYCODE_DPAD_RIGHT)
		press(KEYCODE_DPAD_CENTER)
		waitForText("MAY · 13 RELEASES")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		val place = "content:${missing.id}"
		waitForFocus(place)
		settle(1_000)
		capture("app-calendar-month")
		press(KEYCODE_DPAD_CENTER)
		assertEquals(Route.Item(missing.id, BaseItemKind.EPISODE), page)
		waitForText("Dead Reckoning")
		capture("app-calendar-episode")
		press(KEYCODE_BACK)
		waitForFocus(place)
		waitForText("MAY 2026")
		assertTrue("Nobody asks for the requests of others", seerr.calls.none { "505" in it.path })
	}

	@Test
	fun anEmptyWeekLeadsToTheNextRelease() {
		episode(0, 9, "What the Tide Brought", day("2026-06-17"))
		openApp()
		openCalendar()
		waitForText("Go to Wed 17 Jun")
		capture("app-calendar-empty")
		press(KEYCODE_DPAD_CENTER)
		waitForText("1 RELEASE")
		assertEquals("days:${id(6001)}", focused)
	}
}
