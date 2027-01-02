package app.crackflix.tv.calendar

import app.crackflix.tv.episode
import app.crackflix.tv.offline
import app.crackflix.tv.ui.calendar.CalendarContent
import app.crackflix.tv.ui.calendar.CalendarFilter
import app.crackflix.tv.ui.calendar.CalendarView
import app.crackflix.tv.ui.calendar.ReleaseStatus
import app.crackflix.tv.ui.model.MetaChip
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The calendar of a profile without a request server. Today is Saturday 23 May 2026, in the week from the 18th to the 24th. */
@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModelTests : FunSpec({
	val today = LocalDate.of(2026, 5, 23)
	val locale = Locale.getDefault()
	beforeTest {
		Dispatchers.setMain(StandardTestDispatcher())
		Locale.setDefault(Locale.UK)
	}
	afterTest {
		Dispatchers.resetMain()
		Locale.setDefault(locale)
	}

	fun withCalendar(start: String = "2026-05-23T19:50:00Z", block: suspend TestScope.(CalendarFixture) -> Unit) = runTest {
		val calendar = CalendarFixture(this, start = start)
		calendar.use { block(it) }
	}

	test("shows what is there, what is missing and what is still to come") {
		withCalendar { calendar ->
			calendar.series(9)
			calendar.add(
				episode(1, 9, 4, 8, "Low Tide").on("2026-05-18"),
				episode(2, 9, 4, 9, "The Islands").on("2026-05-20").withoutFile(),
				episode(3, 9, 4, 10, "Landfall").on("2026-05-24").withoutFile(),
				movie(4, "2026-05-22", "Copper Sky"),
				movie(5, "2026-05-25", "Next week"),
			)
			calendar.state.content shouldBe CalendarContent.Loading
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.items.map { it.subtitle to it.status } shouldContainExactly listOf(
				"S04 E08" to ReleaseStatus.Available,
				"S04 E09" to ReleaseStatus.Missing,
				null to ReleaseStatus.Available,
				"S04 E10" to ReleaseStatus.Scheduled,
			)
			calendar.items.first().facts shouldContainExactly listOf("S04 E08", "Low Tide")
			calendar.state.status shouldBe "Updated just now"
			calendar.state.sources.map { it.label } shouldContainExactly listOf("TV shows", "Movies")
			// Without requests nothing is ever downloading.
			calendar.state.filter.statuses shouldContainExactly
				listOf(ReleaseStatus.Scheduled, ReleaseStatus.Available, ReleaseStatus.Missing)
		}
	}

	test("a month takes one call for its episodes and one for their series") {
		withCalendar { calendar ->
			calendar.series(9)
			calendar.add(episode(1, 9, 1, 1).on("2026-05-01"), episode(2, 9, 1, 2).on("2026-06-07"))
			calendar.preferences.view = CalendarView.Month
			calendar.viewModel.show(CalendarView.Month, today)
			calendar.wait(1.seconds)
			calendar.items.size shouldBe 2
			calendar.library.calls shouldContainExactly listOf("items", "items")
		}
	}

	test("a week that was seen is there at once, and one that is part of a month too") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"), movie(2, "2026-05-13"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.viewModel.show(CalendarView.Month, today)
			calendar.state.content shouldBe CalendarContent.Loading
			calendar.wait(1.seconds)
			calendar.viewModel.show(CalendarView.Week, today.minusWeeks(1).minusDays(3))
			calendar.titles shouldContainExactly listOf("Movie 2")
			val calls = calendar.library.calls.size
			calendar.wait(1.seconds)
			calendar.library.calls.size shouldBe calls
			calendar.preferences.view shouldBe CalendarView.Week
		}
	}

	test("paging quickly only loads the week it stops at") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"), movie(2, "2026-06-13"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.library.ranges.clear()
			for (week in 1L..3L) {
				calendar.viewModel.show(CalendarView.Week, today.plusWeeks(week))
				calendar.wait(0.1.seconds)
			}
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 2")
			calendar.library.ranges shouldContainExactly listOf(LocalDate.of(2026, 6, 8))
		}
	}

	test("a late answer for another week is dropped") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"), movie(2, "2026-05-30"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			val answer = CompletableDeferred<Unit>()
			calendar.library.onItems = { request -> answer.await(); calendar.library.find(request) }
			calendar.viewModel.show(CalendarView.Week, today.plusWeeks(1))
			calendar.wait(1.seconds)
			calendar.viewModel.show(CalendarView.Week, today)
			answer.complete(Unit)
			calendar.wait(1.seconds)
			calendar.state.date shouldBe today
			calendar.titles shouldContainExactly listOf("Movie 1")
		}
	}

	test("an empty week leads to the next release") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-07-03"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.state.content shouldBe CalendarContent.Releases(emptyList(), LocalDate.of(2026, 7, 3))
		}
	}

	test("without a connection the page says so, and tries again") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"))
			calendar.library.onItems = { throw offline() }
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.state.content shouldBe CalendarContent.Offline
			calendar.library.onItems = calendar.library::find
			calendar.viewModel.retry() shouldBe true
			calendar.state.content shouldBe CalendarContent.Loading
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1")
		}
	}

	test("a page without a connection fills itself once there is one") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"))
			calendar.library.onItems = { throw offline() }
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.library.onItems = calendar.library::find
			calendar.wait(1.minutes)
			calendar.titles shouldContainExactly listOf("Movie 1")
		}
	}

	test("the page stays up to date while it is open") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.add(movie(2, "2026-05-22"))
			calendar.wait(7.minutes)
			calendar.titles shouldContainExactly listOf("Movie 2", "Movie 1")
		}
	}

	test("a profile the server no longer accepts has to sign in") {
		withCalendar { calendar ->
			calendar.library.onItems = { throw InvalidStatusException(401) }
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			(calendar.state.content as CalendarContent.Failed).action shouldBe "Sign in"
			calendar.viewModel.retry() shouldBe false
		}
	}

	test("a failed refresh keeps the week and its age") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-23"))
			calendar.viewModel.onShow()
			calendar.wait(4.minutes)
			calendar.state.status shouldBe "Updated 4 min ago"
			calendar.library.onItems = { throw offline() }
			calendar.viewModel.onHide()
			calendar.wait(10.minutes)
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 1")
			calendar.state.status shouldBe "Updated 14 min ago"
		}
	}

	test("announces the next release of today with everything there is to say about it") {
		withCalendar { calendar ->
			val hour = premiere("2026-05-23T21:00:00Z")
			calendar.series(9)
			calendar.add(
				episode(1, 9, 4, 10, "The Islands").copy(premiereDate = hour, communityRating = 8.4f).withoutFile(),
				movie(2, "2026-05-23"),
				movie(3, "2026-05-30"),
			)
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			val announced = calendar.state.tonight!!
			announced.title shouldBe "Series 9"
			announced.time shouldBe LocalTime.of(21, 0)
			announced.overview shouldBe "All about it"
			announced.scores shouldContainExactly listOf(MetaChip.Stars("8.4"))

			calendar.viewModel.show(CalendarView.Week, today.plusWeeks(1))
			calendar.wait(1.seconds)
			calendar.titles shouldContainExactly listOf("Movie 3")
			calendar.state.tonight shouldBe announced
		}
	}

	test("what the profile hides is not announced either, and stays hidden") {
		withCalendar { calendar ->
			calendar.add(movie(2, "2026-05-23"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.state.tonight?.title shouldBe "Movie 2"
			val filter = CalendarFilter(hiddenSources = setOf(calendar.state.sources.last().id))
			calendar.viewModel.onFilter(filter)
			calendar.state.tonight.shouldBeNull()
			calendar.titles shouldContainExactly listOf("Movie 2")
			calendar.preferences.filter shouldBe filter
		}
	}

	test("midnight makes tomorrow today") {
		withCalendar(start = "2026-05-23T23:58:30Z") { calendar ->
			calendar.add(episode(1, 9, 1, 1).on("2026-05-23").withoutFile(), episode(2, 9, 1, 2).on("2026-05-24").withoutFile())
			calendar.viewModel.onShow()
			calendar.wait(1.minutes)
			calendar.state.today shouldBe today
			calendar.items.map { it.status } shouldContainExactly listOf(ReleaseStatus.Scheduled, ReleaseStatus.Scheduled)
			calendar.wait(31.seconds)
			calendar.state.today shouldBe today.plusDays(1)
			// Whoever looks at the page keeps their place.
			calendar.state.date shouldBe today
			calendar.items.map { it.status } shouldContainExactly listOf(ReleaseStatus.Missing, ReleaseStatus.Scheduled)
			calendar.state.tonight?.subtitle shouldBe "S01 E02"
		}
	}

	test("the calendar opens on the new day after a night on another page") {
		withCalendar { calendar ->
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.viewModel.onHide()
			calendar.wait((24 * 60).minutes)
			calendar.viewModel.onShow()
			calendar.state.date shouldBe today.plusDays(1)
		}
	}

	test("details follow the focus and leave out what flies by") {
		withCalendar { calendar ->
			calendar.add(movie(1, "2026-05-18"), movie(2, "2026-05-19"))
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.viewModel.onFocus(calendar.items[0].id)
			calendar.wait(0.1.seconds)
			calendar.viewModel.onFocus(calendar.items[1].id)
			calendar.wait(1.seconds)
			calendar.state.details?.title shouldBe "Movie 2"
			calendar.state.details?.overview shouldBe "All about it"
			calendar.library.calls.filter { it.startsWith("item ") }.size shouldBe 1
		}
	}

	test("a library that is empty says so instead of waiting") {
		withCalendar { calendar ->
			calendar.viewModel.onShow()
			calendar.wait(1.seconds)
			calendar.items.shouldBeEmpty()
			calendar.state.tonight.shouldBeNull()
		}
	}
})
