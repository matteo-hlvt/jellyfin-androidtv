package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.withGroundHalo
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px

/**
 * Explains the colours on the page and counts its releases.
 *
 * @param items what the page shows of the week, or of the month without the days around it. Null while that is not known.
 * @param month name of the month, in front of the counts.
 */
@Composable
internal fun BoxScope.CalendarLegend(sources: List<CalendarSource>, items: List<CalendarItem>?, month: String?, dates: CalendarDates) {
	val colors = CrackflixTheme.colors
	val statuses = ReleaseOrder.filter { status -> items.orEmpty().any { it.status == status } }
	Row(
		Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 144.px, end = 80.px, bottom = 26.px),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Row(horizontalArrangement = Arrangement.spacedBy(22.px), verticalAlignment = Alignment.CenterVertically) {
			sources.forEach { LegendEntry(dates.upper(it.label), sourceColor(it.tone)) }
			if (sources.isNotEmpty() && statuses.isNotEmpty()) Box(Modifier.size(1.px, 16.px).background(colors.lift(.12f)))
			statuses.forEach { status ->
				val look = status.look
				val color = if (look.tone == ChipTone.Neutral) colors.ink(.42f) else colors.chip(look.tone).text
				LegendEntry(dates.upper(stringResource(look.label)), color)
			}
		}
		if (!items.isNullOrEmpty()) {
			val total = pluralStringResource(R.plurals.crackflix_calendar_releases, items.size, items.size)
			val counts = sources.mapNotNull { source ->
				val count = items.count { it.source == source.id }
				if (count == 0 || source.isUnavailable) null
				else stringResource(R.string.crackflix_calendar_source_count, source.label, count)
			}
			Facts(
				(listOf(if (month == null) total else stringResource(R.string.crackflix_calendar_month_count, month, total)) + counts)
					.map(dates::upper),
				mono(400, 14).withGroundHalo(),
				color = colors.ink(.42f),
				gap = 10.px,
				dot = 3.px,
			)
		}
	}
}

/** From what is there to what is still to come, as the legend lists it. */
private val ReleaseOrder = listOf(
	ReleaseStatus.Downloaded,
	ReleaseStatus.Available,
	ReleaseStatus.Downloading,
	ReleaseStatus.Scheduled,
	ReleaseStatus.Requested,
	ReleaseStatus.Missing,
)

@Composable
private fun LegendEntry(label: String, color: Color) {
	Row(horizontalArrangement = Arrangement.spacedBy(8.px), verticalAlignment = Alignment.CenterVertically) {
		Box(Modifier.size(9.px).dot(color, 3.px))
		Text(label, mono(400, 13, 1, .08).withGroundHalo(), color = CrackflixTheme.colors.ink(.42f))
	}
}
