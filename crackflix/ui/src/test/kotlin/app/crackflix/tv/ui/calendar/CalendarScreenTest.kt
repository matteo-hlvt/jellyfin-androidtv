package app.crackflix.tv.ui.calendar

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Test
import org.robolectric.annotation.Config
import java.time.DayOfWeek
import java.time.LocalDate

@Config(qualifiers = "+en-rGB")
class CalendarScreenTest : ScreenTest() {
	private var state by mutableStateOf(CalendarFixtures.week)
	private val shown = mutableListOf<Pair<CalendarView, LocalDate>>()
	private val opened = mutableListOf<String>()
	private val today = CalendarFixtures.today
	private var retries = 0

	/** Keeps the state like the app does: another week or month loads first. */
	private val actions = CalendarActions(
		onShow = { view, date ->
			shown += view to date
			state = state.copy(view = view, date = date, content = if (date == state.date) state.content else CalendarContent.Loading)
		},
		onOpen = { opened += it.id },
		onFocus = { state = state.copy(details = it.copy(overview = it.overview ?: "All about ${it.title}")) },
		onFilter = { state = state.copy(filter = it) },
		onRetry = { retries++ },
	)

	private fun show(
		initial: CalendarState,
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
	) {
		state = initial
		showInShell(RailDestination.Calendar, appearance = appearance, direction = direction) { CalendarScreen(state, actions) }
	}

	private fun load(items: List<CalendarItem>, next: LocalDate? = null) {
		state = state.copy(content = CalendarContent.Releases(items, next))
		settle()
	}

	private fun assertShown(text: String) = compose.onNodeWithText(text).assertIsDisplayed()

	@Test
	fun weekMatchesTheDesign() {
		show(CalendarFixtures.week)
		assertFocused("content:tonight")
		capture("32-calendar-week-banner")
		down()
		assertFocused("days:nightjar-10")
		assertShown("WEEK 33 · 10 – 16 AUG")
		assertShown("11 RELEASES")
		capture("32-calendar-week")
	}

	@Test
	fun monthMatchesTheDesign() {
		show(CalendarFixtures.month)
		assertFocused("content:nightjar-10")
		assertShown("AUGUST 2026")
		assertShown("AUGUST · 51 RELEASES")
		capture("33-calendar-month")
	}

	@Test
	fun weekMovesBetweenDaysAtTheSamePosition() {
		show(CalendarFixtures.week)
		left()
		assertFocused("rail:Calendar")
		right()
		assertFocused("content:tonight")
		down()
		left()
		assertFocused("rail:Calendar")
		right()
		assertFocused("days:nightjar-10")
		down()
		right()
		assertFocused("days:harrow-sons-11")
		right(2)
		// Thursday has a single release.
		assertFocused("days:harbourlight-13")
		right(2)
		assertFocused("days:salt-iron-15")
		right()
		assertFocused("days:salt-iron-15")
		down(2)
		assertFocused("days:blackthorn-15")
		up(2)
		assertFocused("content:tonight")
		down()
		assertFocused("days:salt-iron-15")
		up(2)
		assertFocused("toolbar:previous")
		back()
		assertFocused("rail:Calendar")
	}

	@Test
	fun busyDayScrollsInItsColumn() {
		val items = CalendarFixtures.episodes(today, 5) + CalendarFixtures.weekItems.drop(2)
		show(CalendarFixtures.week.copy(tonight = null, content = CalendarContent.Releases(items)))
		assertFocused("days:episode-1")
		capture("32-calendar-week-busy-day")
		down(2)
		assertFocused("days:episode-3")
		capture("32-calendar-week-scrolled")
		down(4)
		assertFocused("days:episode-5")
		capture("32-calendar-week-scrolled-end")
		right()
		assertFocused("days:harrow-sons-11")
		up(2)
		assertFocused("tabs:Week")
	}

	@Test
	fun daysThatAreOverCannotBeFocused() {
		show(CalendarFixtures.week.copy(today = today.plusDays(3), tonight = null))
		assertFocused("days:harbourlight-13")
		left()
		assertFocused("rail:Calendar")
		right()
		assertFocused("days:harbourlight-13")
		capture("32-calendar-week-past-days")
	}

	@Test
	fun weekThatIsOverLeavesFocusInTheToolbar() {
		show(CalendarFixtures.week.copy(today = today.plusWeeks(2), date = today, tonight = null))
		assertFocused("toolbar:previous")
		down()
		assertFocused("toolbar:previous")
		capture("32-calendar-week-over")
	}

	@Test
	fun pagingKeepsTheWeekday() {
		show(CalendarFixtures.week)
		down()
		right(2)
		assertFocused("days:vesper-station-12")
		up(2)
		assertFocused("toolbar:previous")
		right()
		select()
		assertEquals(CalendarView.Week to LocalDate.of(2026, 8, 19), shown.last())
		assertFocused("toolbar:next")
		capture("32-calendar-week-loading")
		load(CalendarFixtures.weekItems.map { it.copy(id = "${it.id}-next", date = it.date.plusWeeks(1)) })
		assertFocused("toolbar:next")
		down(2)
		assertFocused("days:vesper-station-12-next")
	}

	@Test
	fun jumpToTodayStartsAnew() {
		show(CalendarFixtures.week.copy(date = today.plusWeeks(3), content = CalendarContent.Loading))
		up()
		right(9)
		assertFocused("toolbar:today")
		select()
		assertEquals(CalendarView.Week to today, shown.last())
		assertFocused("toolbar:today")
		load(CalendarFixtures.weekItems)
		assertFocused("content:tonight")
		down()
		right(3)
		up(2)
		right(9)
		select()
		assertFocused("content:tonight")
		down()
		assertFocused("days:nightjar-10")
	}

	@Test
	fun monthMovesThroughChipsAndSkipsEmptyDays() {
		show(CalendarFixtures.month)
		left()
		assertFocused("rail:Calendar")
		right()
		assertFocused("content:nightjar-10")
		down()
		assertFocused("content:copper-sky-10")
		right()
		assertFocused("content:harbourlight-11")
		right()
		assertFocused("content:blackthorn-12")
		right()
		// Nothing is released on the 13th.
		assertFocused("content:harrow-sons-14")
		up()
		assertFocused("content:blackthorn-7")
		up(2)
		assertFocused("content:glasshouse-31-7")
		up()
		assertFocused("toolbar:previous")
		down()
		assertFocused("content:glasshouse-31-7")
		left(4)
		assertFocused("content:harrow-sons-27-7")
		// The third is empty, so the week below it follows.
		down()
		assertFocused("content:nightjar-10")
		down(9)
		assertFocused("content:dead-reckoning-31")
	}

	@Test
	fun pillShowsTheDetailsOfTheFocusedRelease() {
		show(CalendarFixtures.month)
		right()
		assertFocused("content:harbourlight-11")
		assertShown("TUE 11 AUG · 20:30")
		assertShown("All about Harbourlight")
	}

	@Test
	fun monthListsEverythingOfOneDay() {
		show(CalendarFixtures.month)
		right(3)
		capture("33-calendar-month-more")
		press(Key.Menu)
		assertFocused("list:harrow-sons-14")
		capture("33-calendar-month-day")
		down(2)
		select()
		assertEquals(listOf("wolf-whistle-14"), opened)
		assertFocused("content:harrow-sons-14")
		compose.onNode(hasTestTag("content:harrow-sons-14")).performTouchInput { longClick() }
		settle()
		assertFocused("list:harrow-sons-14")
		back()
		assertFocused("content:harrow-sons-14")
	}

	@Test
	fun changingTheViewStaysAtTheFocusedDay() {
		show(CalendarFixtures.month)
		down(2)
		assertFocused("content:nightjar-17")
		up(9)
		assertFocused("tabs:Month")
		left()
		select()
		// The way up passed through the first week.
		assertEquals(CalendarView.Week to LocalDate.of(2026, 7, 27), shown.last())
		assertFocused("tabs:Week")
	}

	@Test
	fun monthPagesFromTheMonthOnScreen() {
		show(CalendarFixtures.month)
		up(2)
		right(9)
		left(2)
		assertFocused("toolbar:next")
		select()
		// Focus was on 27 July, which the page of August also shows.
		assertEquals(CalendarView.Month to LocalDate.of(2026, 9, 10), shown.last())
		capture("33-calendar-month-loading")
	}

	@Test
	fun filtersHideSourcesAndStates() {
		show(CalendarFixtures.week.copy(tonight = null))
		up()
		right(9)
		left()
		assertFocused("toolbar:filters")
		select()
		assertFocused("list:source-shows")
		select()
		capture("32-calendar-filters")
		back()
		assertFocused("toolbar:filters")
		assertEquals(setOf("shows"), state.filter.hiddenSources)
		compose.onAllNodesWithText("The Silent Coast").assertCountEquals(0)
		assertShown("5 RELEASES")
		down()
		assertFocused("days:copper-sky-10")
		state = state.copy(filter = state.filter.copy(hiddenSources = setOf("shows", "movies")))
		settle()
		assertFocused("content:action")
		capture("32-calendar-filtered-empty")
		select()
		assertEquals(0, state.filter.activeCount)
		assertFocused("days:nightjar-10")
	}

	@Test
	fun emptyWeekLeadsToTheNextRelease() {
		show(CalendarFixtures.week.copy(content = CalendarContent.Releases(emptyList(), LocalDate.of(2026, 8, 28))))
		assertFocused("content:action")
		assertShown("Go to Fri 28 Aug")
		capture("32-calendar-week-empty")
		up()
		assertFocused("toolbar:previous")
		down()
		select()
		assertEquals(CalendarView.Week to LocalDate.of(2026, 8, 28), shown.last())
		load(CalendarFixtures.weekItems.map { it.copy(date = it.date.plusDays(17)) })
		assertFocused("content:tonight")
		down()
		assertFocused("days:the-silent-coast-11")
	}

	@Test
	fun failuresOfferToTryAgain() {
		show(CalendarFixtures.week.copy(content = CalendarContent.Failed()))
		assertFocused("content:action")
		capture("32-calendar-error")
		select()
		assertEquals(1, retries)
		state = state.copy(content = CalendarContent.Offline)
		settle()
		assertFocused("content:action")
		capture("32-calendar-offline")
		state = state.copy(content = CalendarContent.Failed("Signed out.", action = "Sign in"))
		settle()
		assertShown("Signed out.")
		assertShown("Sign in")
	}

	@Test
	fun theStatusSaysWhatIsMissing() {
		show(CalendarFixtures.week.copy(status = "Requests unavailable", isIncomplete = true))
		assertShown("REQUESTS UNAVAILABLE")
		capture("32-calendar-incomplete")
	}

	@Test
	fun oneSourceCanFail() {
		show(CalendarFixtures.month.copy(sources = CalendarFixtures.sources.map { it.copy(isUnavailable = it.id == "movies") }))
		assertShown("RADARR UNAVAILABLE")
		compose.onAllNodesWithText("RADARR 22").assertCountEquals(0)
		capture("33-calendar-source-failed")
	}

	@Test
	fun focusStaysOnTheDayWhenAReleaseDisappears() {
		show(CalendarFixtures.week)
		down(2)
		right()
		assertFocused("days:harrow-sons-11")
		load(CalendarFixtures.weekItems.filter { it.id != "harrow-sons-11" })
		assertFocused("days:the-silent-coast-11")
		select()
		assertEquals(listOf("the-silent-coast-11"), opened)
	}

	@Test
	fun missingFactsAndLongTitlesLeaveNoHoles() {
		val long = "The Extraordinarily Long and Winding Story of a Lighthouse Keeper and His Many Regrets"
		val bare = CalendarItem("bare", today, long)
		val full = CalendarFixtures.weekItems.first().copy(title = long, facts = listOf("S04 E10", long, "46m"))
		val items = listOf(bare, full.copy(id = "full", status = ReleaseStatus.Available)) +
			CalendarFixtures.weekItems.drop(2).map { it.copy(status = ReleaseStatus.Missing, title = long) }
		show(CalendarFixtures.week.copy(content = CalendarContent.Releases(items), tonight = full, status = null))
		capture("32-calendar-week-long")
		state = state.copy(tonight = null)
		settle()
		assertFocused("days:bare")
		capture("32-calendar-week-bare")
	}

	@Test
	fun weekWorksFromRightToLeftInTheLightTheme() {
		show(CalendarFixtures.week.copy(firstDayOfWeek = DayOfWeek.SUNDAY), CrackflixAppearance(light = true), LayoutDirection.Rtl)
		down()
		left()
		assertFocused("days:the-silent-coast-11")
		right()
		assertFocused("days:nightjar-10")
		capture("32-calendar-week-rtl-light")
	}

	@Test
	fun monthInTheLightTheme() {
		show(CalendarFixtures.month, CrackflixAppearance(light = true))
		capture("33-calendar-month-light")
	}
}
