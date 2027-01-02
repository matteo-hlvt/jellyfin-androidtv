package app.crackflix.tv.ui.calendar

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import app.crackflix.tv.ui.component.LocalFixedTime
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.WeekFields
import java.util.Locale

/** Writes dates and times the way the language and the clock setting of the television ask for. */
@Immutable
internal class CalendarDates(private val locale: Locale, use24Hours: Boolean) {
	private val time = formatter(if (use24Hours) "Hm" else "hm")
	private val dayAndMonth = formatter("dMMM")
	private val short = formatter("EEEdMMM")
	private val spoken = formatter("EEEEdMMMM")
	private val monthAndYear = formatter("MMMMy")
	private val month = DateTimeFormatter.ofPattern("LLLL", locale)

	private fun formatter(skeleton: String) = DateTimeFormatter.ofPattern(DateFormat.getBestDateTimePattern(locale, skeleton), locale)

	/** "21:00" */
	fun time(time: LocalTime): String = this.time.format(time)

	/** "Mon 10 Aug" */
	fun short(date: LocalDate): String = short.format(date)

	/** "Monday 10 August" */
	fun spoken(date: LocalDate): String = spoken.format(date)

	/** "Mon" */
	fun weekday(date: LocalDate): String = date.dayOfWeek.getDisplayName(TextStyle.SHORT_STANDALONE, locale)

	/** "August" */
	fun month(date: LocalDate): String = month.format(date)

	/** "August 2026" */
	fun monthAndYear(date: LocalDate): String = monthAndYear.format(date)

	/** "10 – 16 Aug", with the year when it is not the one of [today]. */
	fun range(start: LocalDate, end: LocalDate, today: LocalDate): String {
		val pattern = DateFormat.getBestDateTimePattern(locale, "dMMM")
		val startsWithDay = pattern.indexOf('d') < pattern.indexOfFirst { it == 'M' || it == 'L' }
		val range = when {
			start.month != end.month -> "${dayAndMonth.format(start)} – ${dayAndMonth.format(end)}"
			startsWithDay -> "${start.dayOfMonth} – ${dayAndMonth.format(end)}"
			else -> "${dayAndMonth.format(start)} – ${end.dayOfMonth}"
		}
		return if (end.year == today.year) range else "$range ${end.year}"
	}

	fun upper(text: String): String = text.uppercase(locale)
}

@Composable
internal fun rememberCalendarDates(): CalendarDates {
	val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
	val use24Hours = DateFormat.is24HourFormat(LocalContext.current) || LocalFixedTime.current != null
	return remember(locale, use24Hours) { CalendarDates(locale, use24Hours) }
}

/** Number of the week that starts on this day. Weeks that start on Monday are numbered as in ISO 8601. */
internal fun LocalDate.weekNumber(): Int =
	get(WeekFields.of(dayOfWeek, if (dayOfWeek == DayOfWeek.MONDAY) 4 else 1).weekOfWeekBasedYear())

internal val LocalDate.isWeekend: Boolean get() = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY
