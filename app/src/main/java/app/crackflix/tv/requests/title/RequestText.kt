package app.crackflix.tv.requests.title

import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.Quota
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import org.jellyfin.androidtv.R
import java.text.NumberFormat
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Currency
import java.util.Locale

/** Words about requests and about titles that are not in the library. */
internal class RequestText(
	private val strings: Strings,
	private val text: MediaText,
	private val clock: Clock = Clock.systemDefaultZone(),
) {
	val today: LocalDate get() = LocalDate.now(clock)

	/** "2h ago", and the date when that was more than a week ago. */
	fun ago(time: Instant): String {
		val minutes = ChronoUnit.MINUTES.between(time, clock.instant())
		val date = time.atZone(clock.zone).toLocalDate()
		val days = ChronoUnit.DAYS.between(date, today)
		return when {
			minutes < 1 -> strings[R.string.crackflix_request_title_just_now]
			minutes < MinutesPerHour -> strings[R.string.crackflix_request_title_minutes_ago, minutes]
			minutes < MinutesPerDay -> strings[R.string.crackflix_request_title_hours_ago, minutes / MinutesPerHour]
			days <= 1 -> strings[R.string.crackflix_request_title_yesterday]
			days <= RecentDays -> strings[R.string.crackflix_request_title_days_ago, days]
			else -> text.date(date)
		}
	}

	/** TMDB counts all money in US dollars. */
	fun dollars(amount: Long): String = NumberFormat.getCurrencyInstance(Locale.getDefault()).run {
		currency = Currency.getInstance("USD")
		maximumFractionDigits = 0
		format(amount)
	}

	/** "Swedish". TMDB gives two letters, among them some that are not a language. */
	fun language(code: String?): String? {
		val name = code?.let { Locale.forLanguageTag(LanguagesOfTmdb[it] ?: it).displayLanguage } ?: return null
		return name.takeIf { it.isNotBlank() && !it.equals(LanguagesOfTmdb[code] ?: code, ignoreCase = true) }
			?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
	}

	/** "Returning series" */
	fun release(status: String?): String? = when (status) {
		null, "" -> null
		"Rumored" -> strings[R.string.crackflix_request_title_rumored]
		"Planned" -> strings[R.string.crackflix_request_title_planned]
		"In Production" -> strings[R.string.crackflix_request_title_in_production]
		"Post Production" -> strings[R.string.crackflix_request_title_post_production]
		"Released" -> strings[R.string.crackflix_request_title_released]
		"Canceled", "Cancelled" -> strings[R.string.crackflix_request_title_canceled]
		"Returning Series" -> strings[R.string.crackflix_request_title_returning]
		"Ended" -> strings[R.string.crackflix_request_title_ended]
		"Pilot" -> strings[R.string.crackflix_request_title_pilot]
		else -> status
	}

	/** "3 of 5 movies left this week". Null without a limit. */
	fun left(quota: Quota, type: MediaType): String? {
		val limit = quota.limit ?: return null
		val left = quota.remaining ?: return null
		val isMovie = type == MediaType.MOVIE
		return when (val days = quota.days) {
			null -> strings[
				if (isMovie) R.string.crackflix_request_title_movies_left else R.string.crackflix_request_title_seasons_left, left, limit,
			]

			1 -> strings[
				if (isMovie) R.string.crackflix_request_title_movies_left_today else R.string.crackflix_request_title_seasons_left_today, left, limit,
			]

			DaysPerWeek -> strings[
				if (isMovie) R.string.crackflix_request_title_movies_left_week else R.string.crackflix_request_title_seasons_left_week, left, limit,
			]

			else -> strings[
				if (isMovie) R.string.crackflix_request_title_movies_left_days else R.string.crackflix_request_title_seasons_left_days,
				left, limit, days,
			]
		}
	}

	/** "You’ve used your 5 movie requests for 7 days." Null when the numbers are not known. */
	fun usedUp(quota: Quota?, type: MediaType): String? {
		val limit = quota?.limit ?: return null
		val left = quota.remaining ?: 0
		if (left > 0 && !quota.restricted) return strings.quantity(R.plurals.crackflix_request_title_quota_too_many, left)
		val isMovie = type == MediaType.MOVIE
		return when (val days = quota.days) {
			null -> strings[if (isMovie) R.string.crackflix_request_title_quota_movies else R.string.crackflix_request_title_quota_seasons, limit]
			1 -> strings[
				if (isMovie) R.string.crackflix_request_title_quota_movies_day else R.string.crackflix_request_title_quota_seasons_day, limit,
			]

			else -> strings[
				if (isMovie) R.string.crackflix_request_title_quota_movies_days else R.string.crackflix_request_title_quota_seasons_days, limit, days,
			]
		}
	}

	private companion object {
		const val MinutesPerHour = 60
		const val MinutesPerDay = 24 * 60
		const val DaysPerWeek = 7
		const val RecentDays = 7

		/** Cantonese has a code of its own there. */
		val LanguagesOfTmdb = mapOf("cn" to "yue", "xx" to "zxx")
	}
}
