package app.crackflix.tv.calendar

import org.jellyfin.sdk.model.api.BaseItemDto
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime

/** When something comes out. Without a [time] only the day is known. */
internal data class ReleaseMoment(val day: LocalDate, val time: LocalTime? = null)

/**
 * When this item premieres, in [zone].
 *
 * The server writes a date without a time as midnight in UTC, and some metadata has midnight in the zone of the server. Both mean the day
 * and not the hour. Anything else is a moment, which can be on another day here.
 */
internal fun BaseItemDto.premiereIn(zone: ZoneId): ReleaseMoment? {
	// The SDK has converted the date to the zone of the device. The year 1 stands for no date.
	val premiere = premiereDate?.takeIf { it.year > 1 }?.atZone(ZoneId.systemDefault()) ?: return null
	val utc = premiere.withZoneSameInstant(ZoneOffset.UTC)
	val local = premiere.withZoneSameInstant(zone)
	return when {
		utc.toLocalTime() == LocalTime.MIDNIGHT -> ReleaseMoment(utc.toLocalDate())
		local.toLocalTime() == LocalTime.MIDNIGHT -> ReleaseMoment(local.toLocalDate())
		else -> ReleaseMoment(local.toLocalDate(), local.toLocalTime())
	}
}

/** The time of day this series is on, if it is known and the series is on at the weekday of [day]. */
internal fun BaseItemDto.airTimeOn(day: LocalDate): LocalTime? =
	airTime?.takeIf { airDays.orEmpty().any { it.serialName.equals(day.dayOfWeek.name, ignoreCase = true) } }?.let(::parseAirTime)

private val AirTime = Regex("""(\d{1,2})(?:[:.](\d{2}))?\s*(?:([ap])\.?m\.?)?""", RegexOption.IGNORE_CASE)

/** Reads "21:00", "9:00 PM" and "9pm". The server keeps whatever the metadata says. */
@Suppress("MagicNumber")
internal fun parseAirTime(text: String): LocalTime? {
	val (hours, minutes, half) = AirTime.matchEntire(text.trim())?.destructured ?: return null
	if (minutes.isEmpty() && half.isEmpty()) return null
	val hour = when (half.lowercase()) {
		"" -> hours.toInt()
		else -> hours.toInt().takeIf { it in 1..12 }?.let { it % 12 + if (half.equals("p", ignoreCase = true)) 12 else 0 } ?: return null
	}
	val minute = minutes.ifEmpty { "0" }.toInt()
	return if (hour in 0..23 && minute in 0..59) LocalTime.of(hour, minute) else null
}

/** As the SDK wants it: in the zone of the device. */
internal fun ZonedDateTime.forServer(): LocalDateTime = withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()

/** A run of days, both ends included. */
internal data class Days(val first: LocalDate, val last: LocalDate) {
	operator fun contains(day: LocalDate): Boolean = day in first..last
	operator fun contains(days: Days): Boolean = days.first in this && days.last in this

	/** The same days with [count] more at both ends. */
	fun widened(count: Long) = Days(first.minusDays(count), last.plusDays(count))
}
