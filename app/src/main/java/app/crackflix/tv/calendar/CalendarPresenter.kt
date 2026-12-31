package app.crackflix.tv.calendar

import app.crackflix.tv.library.Failure
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.calendar.CalendarContent
import app.crackflix.tv.ui.calendar.CalendarItem
import app.crackflix.tv.ui.calendar.CalendarSource
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.ChipTone
import org.jellyfin.androidtv.R
import java.time.Duration
import java.time.Instant
import java.time.LocalDateTime

/** Turns releases into what the calendar shows. */
internal class CalendarPresenter(private val text: MediaText, private val strings: Strings) {
	/** The two kinds of titles, which the calendar tells apart by colour. */
	val sources: List<CalendarSource> = listOf(
		CalendarSource(ReleaseKind.Show.name, strings[R.string.crackflix_calendar_shows], ChipTone.Violet, CrackflixIcons.Tv),
		CalendarSource(ReleaseKind.Movie.name, strings[R.string.crackflix_calendar_movies], ChipTone.Cyan, CrackflixIcons.Film),
	)

	/** @param details what was loaded about this release in particular. */
	fun item(release: Release, now: LocalDateTime, details: ReleaseDetails? = null): CalendarItem {
		val about = details?.or(release.about) ?: release.about
		val status = release.statusAt(now)
		val download = release.download?.takeUnless { release.isHere || it.isComplete }
		return CalendarItem(
			id = release.id,
			date = release.date,
			title = release.title,
			time = release.time,
			subtitle = release.subtitle,
			// Tells the episodes of a series apart in the month. The length of a movie would say nothing there.
			note = release.subtitle.takeIf { release.kind == ReleaseKind.Show },
			art = release.art,
			source = release.kind.name,
			status = status,
			progress = download?.progress,
			remaining = download?.timeLeft?.let(text::timeLeft),
			facts = about.facts,
			scores = about.scores,
			formats = about.formats,
			overview = about.overview,
		)
	}

	fun failure(failure: Failure): CalendarContent = when (failure) {
		Failure.Offline -> CalendarContent.Offline
		Failure.SignedOut ->
			CalendarContent.Failed(strings[R.string.crackflix_signed_out_message], strings[R.string.crackflix_sign_in])

		Failure.NotFound, Failure.Server -> CalendarContent.Failed()
	}

	/** What is missing on the calendar, or how old it is. */
	fun status(gap: Gap?, loadedAt: Instant, now: Instant): String {
		val age = Duration.between(loadedAt, now)
		return when {
			gap == Gap.Requests -> strings[R.string.crackflix_calendar_no_requests]
			gap == Gap.Library -> strings[R.string.crackflix_calendar_no_library]
			age.toMinutes() < 1 -> strings[R.string.crackflix_calendar_updated_now]
			age.toHours() < 1 -> strings[R.string.crackflix_calendar_updated_minutes, age.toMinutes().toInt()]
			else -> strings[R.string.crackflix_calendar_updated_hours, age.toHours().toInt()]
		}
	}
}
