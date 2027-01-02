package app.crackflix.tv.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale

@RunWith(RobolectricTestRunner::class)
class CalendarDatesTest {
	private val today = LocalDate.of(2026, 8, 10)

	private fun CalendarDates.week(start: LocalDate) = range(start, start.plusDays(6), today)

	@Test
	fun datesFollowTheLanguage() {
		val british = CalendarDates(Locale.UK, use24Hours = true)
		assertEquals("10 – 16 Aug", british.week(today))
		assertEquals("27 Jul – 2 Aug", british.week(LocalDate.of(2026, 7, 27)))
		assertEquals("28 Dec – 3 Jan 2027", british.week(LocalDate.of(2026, 12, 28)))
		assertEquals("21:00", british.time(LocalTime.of(21, 0)))

		val american = CalendarDates(Locale.US, use24Hours = false)
		assertEquals("Aug 9 – 15", american.week(LocalDate.of(2026, 8, 9)))
		assertEquals("Mon, Aug 10", american.short(today))
		assertEquals("August 2026", american.monthAndYear(today))
	}

	@Test
	fun viewsStartOnTheFirstDayOfTheWeek() {
		assertEquals(LocalDate.of(2026, 8, 9), CalendarView.Week.days(today, DayOfWeek.SUNDAY).first())
		assertEquals(LocalDate.of(2026, 7, 26), CalendarView.Month.days(today, DayOfWeek.SUNDAY).first())
		// February 2027 starts on a Monday and fits in four weeks. The page still shows six.
		val february = CalendarView.Month.days(LocalDate.of(2027, 2, 20), DayOfWeek.MONDAY)
		assertEquals(LocalDate.of(2027, 2, 1), february.first())
		assertEquals(42, february.size)
	}

	@Test
	fun weeksAreNumberedByTheirFirstDay() {
		assertEquals(33, today.weekNumber())
		assertEquals(53, LocalDate.of(2026, 12, 28).weekNumber())
		assertEquals(1, LocalDate.of(2026, 12, 27).weekNumber())
	}
}
