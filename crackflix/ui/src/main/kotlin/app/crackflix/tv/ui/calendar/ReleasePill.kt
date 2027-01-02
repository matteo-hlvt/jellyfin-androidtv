package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.MetaChipSize
import app.crackflix.tv.ui.component.MetaChips
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.rememberReflection
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import java.time.LocalTime

private val PillShape = RoundedCornerShape(16.px)

/** Announces a release of today above the week. Select opens it. */
@Composable
internal fun TonightBanner(item: CalendarItem, group: FocusGroup, key: String, handler: ReleaseHandler, modifier: Modifier = Modifier) {
	val focused by group.isFocused(key)
	val isEvening = item.time != null && item.time >= Evening
	val moment = stringResource(if (isEvening) R.string.crackflix_calendar_tonight else R.string.crackflix_calendar_today)
	val description = releaseDescription(item, handler.sourceOf(item), handler.dates)
	PillFrame(
		modifier
			.focusItem(group, key)
			.pressable { handler.onOpen(item) }
			.semantics { contentDescription = "$moment, $description" }
			.focusRing(rememberFocusTransition(focused), PillShape, 16.px),
		fill = if (focused) .1f else .05f,
	) { ReleaseSummary(item, moment, handler.dates) }
}

private val Evening: LocalTime = LocalTime.of(17, 0)

/** Details of the focused release. It mirrors focus and can never be focused itself. */
@Composable
internal fun FocusedReleasePill(focused: CalendarItem?, handler: ReleaseHandler, modifier: Modifier = Modifier) {
	val shown = rememberReflection(focused?.let { Reflection(it.id, it.title) })?.id
	PillFrame(modifier) {
		// Only the release itself is delayed. Details that arrive for it show at once.
		if (focused != null && shown == focused.id) ReleaseSummary(focused, handler.dates.short(focused.date), handler.dates)
	}
}

/** Takes the place of the pill when no release of the week can be focused. */
@Composable
internal fun PastWeekPill(modifier: Modifier = Modifier) = PillFrame(modifier) {
	Icon(CrackflixIcons.CalendarDays, 24.px, Modifier.padding(start = 8.px), tint = CrackflixTheme.colors.ink(.5f))
	Text(stringResource(R.string.crackflix_calendar_past_week), rubik(400, 18), color = CrackflixTheme.colors.ink(.66f))
}

@Composable
private fun PillFrame(modifier: Modifier, fill: Float = .05f, content: @Composable RowScope.() -> Unit) {
	val colors = CrackflixTheme.colors
	Row(
		modifier
			.fillMaxWidth()
			.height(84.px)
			.background(colors.lift(fill), PillShape)
			.border(1.px, colors.lift(.09f), PillShape)
			.padding(horizontal = 17.px),
		horizontalArrangement = Arrangement.spacedBy(18.px),
		verticalAlignment = Alignment.CenterVertically,
		content = content,
	)
}

@Composable
private fun RowScope.ReleaseSummary(item: CalendarItem, moment: String, dates: CalendarDates) {
	val colors = CrackflixTheme.colors
	val status = item.status?.look
	Box(Modifier.size(40.px, 60.px).clip(RoundedCornerShape(7.px))) {
		Artwork(item.art, Modifier.size(40.px, 60.px))
		if (status != null) {
			Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.px).background(colors.chip(status.tone).text))
		}
	}
	Column(Modifier.widthIn(max = 640.px)) {
		val kicker = listOfNotNull(moment, item.time?.let(dates::time)).joinToString(" · ")
		Text(dates.upper(kicker), mono(500, 11, 1, .16), color = colors.chipCyan.text)
		Row(Modifier.padding(top = 11.px), Arrangement.spacedBy(12.px)) {
			Text(item.title, rubik(600, 22, 1, -.012), Modifier.weight(1f, fill = false).alignByBaseline())
			Facts(item.facts, rubik(400, 15), Modifier.widthIn(max = 320.px).alignByBaseline(), colors.ink(.55f), gap = 6.px, dot = 3.px)
		}
	}
	Row(horizontalArrangement = Arrangement.spacedBy(8.px), verticalAlignment = Alignment.CenterVertically) {
		if (item.scores.isNotEmpty()) MetaChips(item.scores, MetaChipSize.Small)
		if (status != null) {
			TintedChip(
				dates.upper(statusText(item).orEmpty()),
				status.tone,
				height = 30,
				padding = 11,
				radius = 9,
				style = mono(500, 11, 1, .1),
				icon = status.icon,
			)
		}
		if (item.status == ReleaseStatus.Downloading) {
			if (item.progress != null) ProgressBar(item.progress, Modifier.width(110.px), height = 4)
			if (item.remaining != null) Text(dates.upper(item.remaining), mono(400, 13), color = colors.ink(.42f))
		}
		if (item.formats.isNotEmpty()) MetaChips(item.formats, MetaChipSize.Small)
	}
	if (item.overview != null) {
		Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
			Text(item.overview, rubik(400, 15, 1.5), Modifier.widthIn(max = 480.px), color = colors.ink(.62f), maxLines = 2)
		}
	}
}
