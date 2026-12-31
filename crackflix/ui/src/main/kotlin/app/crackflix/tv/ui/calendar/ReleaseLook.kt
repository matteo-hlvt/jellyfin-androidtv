package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono

/** How a download state looks everywhere on the calendar. */
internal class StatusLook(val label: Int, val icon: CrackflixIcon, val tone: ChipTone)

internal val ReleaseStatus.look: StatusLook
	get() = when (this) {
		ReleaseStatus.Scheduled -> StatusLook(R.string.crackflix_calendar_status_scheduled, CrackflixIcons.Clock, ChipTone.Neutral)
		ReleaseStatus.Requested -> StatusLook(R.string.crackflix_calendar_status_requested, CrackflixIcons.Clock, ChipTone.Neutral)
		ReleaseStatus.Downloading -> StatusLook(R.string.crackflix_calendar_status_downloading, CrackflixIcons.Download, ChipTone.Cyan)
		ReleaseStatus.Downloaded -> StatusLook(R.string.crackflix_calendar_status_downloaded, CrackflixIcons.Check, ChipTone.Green)
		ReleaseStatus.Available -> StatusLook(R.string.crackflix_calendar_status_available, CrackflixIcons.Check, ChipTone.Green)
		ReleaseStatus.Missing -> StatusLook(R.string.crackflix_calendar_status_missing, CrackflixIcons.CircleAlert, ChipTone.Amber)
	}

/** The line that marks today. */
internal val TodayLine: Brush = Brush.horizontalGradient(listOf(CrackflixPalette.Cyan, CrackflixPalette.Pink))

/** Colour of the dot that stands for a source. */
@Composable
internal fun sourceColor(tone: ChipTone?): Color = when (tone) {
	ChipTone.Cyan -> CrackflixPalette.Cyan
	ChipTone.Violet -> CrackflixPalette.Violet
	ChipTone.Green -> CrackflixPalette.Green
	ChipTone.Amber -> CrackflixPalette.Amber
	ChipTone.Pink -> CrackflixPalette.Pink
	ChipTone.Red -> CrackflixPalette.Red
	ChipTone.Neutral, null -> CrackflixTheme.colors.ink(.42f)
}

/** The dot that stands for a source or a state. */
internal fun Modifier.dot(color: Color, radius: Dp): Modifier = background(color, RoundedCornerShape(radius))

/** Marks the current day. */
@Composable
internal fun TodayBadge(height: Int, padding: Int, radius: Int, textSize: Int, modifier: Modifier = Modifier) = TintedChip(
	text = stringResource(R.string.crackflix_calendar_today).uppercase(),
	tone = ChipTone.Cyan,
	modifier = modifier,
	height = height,
	padding = padding,
	radius = radius,
	style = mono(600, textSize, 1, .12),
)

/** What TalkBack says for a release. */
@Composable
internal fun releaseDescription(item: CalendarItem, source: CalendarSource?, dates: CalendarDates): String = listOfNotNull(
	item.title,
	item.subtitle,
	dates.spoken(item.date),
	item.time?.let(dates::time) ?: item.note?.takeIf { item.subtitle == null },
	source?.label,
	statusText(item),
).joinToString()

/** "Scheduled", or "Downloading · 64%" as long as the progress is known. */
@Composable
internal fun statusText(item: CalendarItem): String? {
	val label = stringResource((item.status ?: return null).look.label)
	val progress = item.progress?.takeIf { item.status == ReleaseStatus.Downloading } ?: return label
	return stringResource(R.string.crackflix_calendar_status_progress, label, (progress.coerceIn(0f, 1f) * 100).toInt())
}
