package app.crackflix.tv.text

import org.jellyfin.androidtv.R
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.math.roundToInt
import kotlin.time.Duration
import kotlin.time.toJavaDuration

/**
 * Formats times, counts and scores the way the design writes them.
 *
 * @param dayAndMonth pattern of a date without a year in the language of the TV.
 */
class MediaText(
	private val strings: Strings,
	private val clock: Clock = Clock.systemDefaultZone(),
	private val uses24Hours: () -> Boolean = { true },
	private val dayAndMonth: () -> String = { "d MMM" },
) {
	/** "2h 08m", "2h" or "48m". Anything under a minute counts as one. */
	fun duration(duration: Duration): String {
		val total = duration.inWholeMinutes.toInt().coerceAtLeast(1)
		val hours = total / MinutesPerHour
		val minutes = total % MinutesPerHour
		return when {
			hours == 0 -> strings[R.string.crackflix_minutes, minutes]
			minutes == 0 -> strings[R.string.crackflix_hours, hours]
			else -> strings[R.string.crackflix_hours_minutes, hours, minutes]
		}
	}

	/** "18m left" */
	fun timeLeft(duration: Duration): String = strings[R.string.crackflix_time_left, duration(duration)]

	/** "Ends at 21:58", for something that starts now and takes [duration]. */
	fun endsAt(duration: Duration): String = strings[R.string.crackflix_ends_at, time(clock.instant() + duration.toJavaDuration())]

	fun time(instant: Instant): String =
		DateTimeFormatter.ofPattern(if (uses24Hours()) "HH:mm" else "h:mm a", Locale.getDefault()).format(instant.atZone(clock.zone))

	/** "23 May 2026", in the order the language uses. */
	fun date(date: LocalDate): String = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(Locale.getDefault()).format(date)

	/** "23 May", with the year when it is not this one. */
	fun shortDate(date: LocalDate): String =
		if (date.year != LocalDate.now(clock).year) date(date) else DateTimeFormatter.ofPattern(dayAndMonth(), Locale.getDefault()).format(date)

	fun shortDate(time: Instant): String = shortDate(time.atZone(clock.zone).toLocalDate())

	/** "S04 E09", "S01 E01–E02" for a double episode, or null when the item has no number. */
	fun episode(season: Int?, episode: Int?, lastEpisode: Int? = null): String? = when {
		episode == null -> null
		season == null -> strings[R.string.crackflix_episode, twoDigits(episode)]
		lastEpisode != null && lastEpisode > episode ->
			strings[R.string.crackflix_season_episodes, twoDigits(season), twoDigits(episode), twoDigits(lastEpisode)]
		else -> strings[R.string.crackflix_season_episode, twoDigits(season), twoDigits(episode)]
	}

	fun seasons(count: Int): String = strings.quantity(R.plurals.crackflix_seasons, count)

	fun episodes(count: Int): String = strings.quantity(R.plurals.crackflix_episodes, count)

	fun items(count: Int): String = strings.quantity(R.plurals.crackflix_items, count)

	/** "8.3" */
	fun score(value: Float): String = "%.1f".format(Locale.getDefault(), value)

	/** "94%" */
	fun percent(value: Float): String = "${value.roundToInt()}%"

	private fun twoDigits(number: Int) = "%02d".format(Locale.ROOT, number)

	private companion object {
		const val MinutesPerHour = 60
	}
}

/** Joins the parts that exist: "S04 E09 · 18m left". */
fun dotted(vararg parts: String?): String? = parts.filterNot { it.isNullOrBlank() }.joinToString(" · ").ifEmpty { null }
