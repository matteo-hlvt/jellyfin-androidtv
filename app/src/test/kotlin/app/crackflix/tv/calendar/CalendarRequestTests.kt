package app.crackflix.tv.calendar

import app.crackflix.tv.episode
import app.crackflix.tv.offline
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.calendar.CalendarContent
import app.crackflix.tv.ui.calendar.CalendarView
import app.crackflix.tv.ui.calendar.ReleaseStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * The calendar with the requests of a profile. "Orbit Nine" (504) comes out on 29 May 2026. "Northwind County" (501) has a third season
 * with six episodes, one a week, that began 17 days ago.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarRequestTests : FunSpec({
	val may = "2026-05-28T19:50:00Z"
	val october = "2025-10-27T19:50:00Z"
	val locale = Locale.getDefault()
	beforeTest { Locale.setDefault(Locale.UK) }
	afterTest {
		Dispatchers.resetMain()
		Locale.setDefault(locale)
	}

	fun withCalendar(start: String, isLinked: Boolean = true, block: suspend TestScope.(CalendarFixture, RequestFixture) -> Unit) = runTest {
		Dispatchers.setMain(StandardTestDispatcher(testScheduler))
		RequestFixture(this, now = { Instant.parse(start) }).use { tv ->
			if (isLinked) tv.link()
			CalendarFixture(this, tv.server, start).use { block(it, tv) }
		}
	}

	test("a requested movie is on the day it comes out, with its download") {
		withCalendar(may) { calendar, tv ->
			val request = tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.item("Orbit Nine").status shouldBe ReleaseStatus.Scheduled
			calendar.item("Orbit Nine").date shouldBe LocalDate.of(2026, 5, 29)
			calendar.state.filter.statuses shouldContain ReleaseStatus.Downloading

			tv.seerr.approve(request)
			tv.seerr.download(request, .64)
			tv.server.onChange()
			calendar.wait(1.seconds)
			calendar.item("Orbit Nine").run {
				status shouldBe ReleaseStatus.Downloading
				progress shouldBe .64f
				remaining shouldBe "12m left"
			}
		}
	}

	test("nothing is missing before a request is approved, or because a movie has opened in cinemas") {
		withCalendar("2026-05-30T12:00:00Z") { calendar, tv ->
			val movie = tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.item("Orbit Nine").status shouldBe ReleaseStatus.Requested
			calendar.state.filter.statuses shouldContain ReleaseStatus.Requested
			tv.seerr.approve(movie)
			tv.server.onChange()
			calendar.wait(1.seconds)
			calendar.item("Orbit Nine").status shouldBe ReleaseStatus.Requested
		}
		withCalendar(october) { calendar, tv ->
			val season = tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(3))
			calendar.viewModel.onShow()
			calendar.viewModel.show(CalendarView.Month, LocalDate.of(2025, 10, 27))
			calendar.wait(1.seconds)
			calendar.items.first().status shouldBe ReleaseStatus.Requested
			tv.seerr.approve(season)
			tv.server.onChange()
			calendar.wait(1.seconds)
			calendar.items.first().status shouldBe ReleaseStatus.Missing
		}
	}

	test("a download moves on while somebody watches, and ends in the library") {
		withCalendar(may) { calendar, tv ->
			val request = tv.seerr.addRequest(AnnasAccount, "movie", 504)
			tv.seerr.approve(request)
			tv.seerr.download(request, .2)
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			tv.seerr.download(request, .7)
			calendar.wait(1.minutes)
			calendar.item("Orbit Nine").progress shouldBe .7f

			tv.seerr.complete(request)
			calendar.add(movie(1, "2026-05-29", "Orbit Nine").withTmdb(504))
			calendar.wait(1.minutes)
			calendar.item("Orbit Nine").status shouldBe ReleaseStatus.Available
		}
	}

	test("only the requested season is on the calendar, and what the library knows appears once") {
		withCalendar(october) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(3))
			calendar.series(9, tmdb = 501)
			calendar.add(episode(1, 9, 3, 1).on("2025-10-10"), episode(2, 9, 3, 2).on("2025-10-17").withoutFile())
			calendar.viewModel.show(CalendarView.Month, LocalDate.of(2025, 10, 27))
			calendar.wait(1.seconds)
			calendar.items.map { it.subtitle to it.status } shouldContainExactly listOf(
				"S03 E01" to ReleaseStatus.Available,
				"S03 E02" to ReleaseStatus.Missing,
				"S03 E03" to ReleaseStatus.Requested,
				"S03 E04" to ReleaseStatus.Scheduled,
				"S03 E05" to ReleaseStatus.Scheduled,
			)
			// The page of the library for what it lists, that of the request server for everything else.
			val releases = calendar.items.map { calendar.viewModel.releaseOf(it.id)!! }
			releases.map { it.item != null } shouldContainExactly listOf(true, true, false, false, false)
			releases.last().request?.tmdbId shouldBe 501
			tv.seerr.calls.filter { "season" in it.path }.size shouldBe 1
		}
	}

	test("what is known about a request is not asked for again") {
		withCalendar(october) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(3))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			tv.seerr.clearRecords()
			calendar.viewModel.show(CalendarView.Week, LocalDate.of(2025, 11, 5))
			calendar.wait(1.seconds)
			calendar.items.map { it.subtitle } shouldContainExactly listOf("S03 E05")
			tv.seerr.calls.map { it.path } shouldContainExactly listOf("request")
		}
	}

	test("an empty week leads to the next request") {
		withCalendar("2026-05-05T19:50:00Z") { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.add(movie(1, "2026-07-01"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.state.content shouldBe CalendarContent.Releases(emptyList(), LocalDate.of(2026, 5, 29))
		}
	}

	test("a profile that is not connected sees no requests and no complaint") {
		withCalendar(may, isLinked = false) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.add(movie(1, "2026-05-28"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1")
			calendar.state.isIncomplete shouldBe false
			calendar.state.status shouldBe "Updated just now"
		}
	}

	test("says when the requests of a connected profile cannot be read, and keeps those from before") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.add(movie(1, "2026-05-28"))
			tv.seerr.failNext("request", Fault.Answer(500, "{}"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1")
			calendar.state.status shouldBe "Requests unavailable"

			calendar.viewModel.retry()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1", "Orbit Nine")
			calendar.state.isIncomplete shouldBe false

			tv.seerr.gateCookie = "closed"
			tv.server.onChange()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1", "Orbit Nine")
			calendar.state.status shouldBe "Requests unavailable"
		}
	}

	test("requests are there even when the library fails") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.library.onItems = { throw offline() }
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Orbit Nine")
			calendar.state.status shouldBe "Library unavailable"
		}
	}

	test("nobody waits for a request server that does not answer") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			val waiting = mutableListOf<CalendarContent>()
			tv.seerr.beforeAnswer = {
				calendar.wait(4.seconds)
				waiting += calendar.state.content
				calendar.wait(2.seconds)
				waiting += calendar.state.content
				tv.seerr.beforeAnswer = {}
			}
			calendar.viewModel.onShow()
			testScheduler.runCurrent()
			calendar.wait(1.seconds)
			waiting shouldContainExactly listOf(CalendarContent.Loading, CalendarContent.Releases(emptyList()))
			calendar.titles shouldContainExactly listOf("Orbit Nine")
		}
	}

	test("a week that was left before its requests arrived gets them the next time") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.add(movie(1, "2026-05-28"), movie(2, "2026-06-04"))
			var visits = 1
			tv.seerr.beforeAnswer = { if (visits-- > 0) calendar.viewModel.show(CalendarView.Week, LocalDate.of(2026, 6, 4)) }
			calendar.viewModel.onShow()
			calendar.wait(2.seconds)
			calendar.titles shouldContainExactly listOf("Movie 2")
			calendar.viewModel.show(CalendarView.Week, LocalDate.of(2026, 5, 28))
			calendar.titles shouldContainExactly listOf("Movie 1")
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1", "Orbit Nine")
		}
	}

	test("a request server that is down is left alone for a while, and comes back by itself") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.add(movie(1, "2026-05-28"))
			tv.seerr.down = 502
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.state.status shouldBe "Requests unavailable"
			tv.seerr.clearRecords()
			for (week in 1L..3L) {
				calendar.viewModel.show(CalendarView.Week, LocalDate.of(2026, 5, 28).plusWeeks(week))
				calendar.wait(1.seconds)
			}
			tv.seerr.calls.shouldBeEmpty()

			tv.seerr.down = null
			calendar.viewModel.show(CalendarView.Week, LocalDate.of(2026, 5, 28))
			calendar.wait(4.minutes)
			calendar.titles shouldContainExactly listOf("Movie 1", "Orbit Nine")
			calendar.state.isIncomplete shouldBe false
		}
	}

	test("a requested title that no longer exists does not stand in the way of the others") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			tv.seerr.addRequest(AnnasAccount, "movie", 505)
			tv.seerr.failNext("movie/505", Fault.Answer(500, """{"message":"Unable to retrieve movie."}"""))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Orbit Nine")
			calendar.state.isIncomplete shouldBe false
		}
	}

	test("nothing Anna requested is on the calendar of Bram, not even when it arrives late") {
		withCalendar(may) { calendar, tv ->
			tv.seerr.addRequest(AnnasAccount, "movie", 504)
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Orbit Nine")

			var switches = 1
			tv.seerr.beforeAnswer = { if (switches-- > 0) tv.signIn(bram) }
			tv.server.onChange()
			calendar.wait(2.seconds)
			calendar.items.shouldBeEmpty()
			tv.link()
			tv.seerr.addRequest(BramsAccount, "movie", 504)
			tv.seerr.clearRecords()
			tv.server.onChange()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Orbit Nine")
			tv.seerr.calls.mapNotNull { it.accountId }.distinct() shouldContainExactly listOf(BramsAccount)

			tv.signIn(anna)
			calendar.wait(1.seconds)
			tv.seerr.calls.last().accountId shouldBe AnnasAccount
		}
	}
})
