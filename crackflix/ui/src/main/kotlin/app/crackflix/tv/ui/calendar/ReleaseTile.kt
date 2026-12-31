package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.focusScale
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** A release in the week: its poster with source, title and state. Without a [group] it cannot be focused. */
@Composable
internal fun ReleaseTile(item: CalendarItem, handler: ReleaseHandler, group: FocusGroup?, modifier: Modifier = Modifier) {
	val source = handler.sourceOf(item)
	val description = releaseDescription(item, source, handler.dates)
	val size = modifier.size(TileWidth.px, TileHeight.px)
	if (group == null) {
		TileContent(item, source, handler.dates, size.clearAndSetSemantics { contentDescription = description })
		return
	}
	val focused by group.isFocused(item.id)
	val transition = rememberFocusTransition(focused)
	TileContent(
		item,
		source,
		handler.dates,
		size
			.focusScale(transition)
			.focusItem(group, item.id)
			.pressable(onLongPress = { handler.onShowDay(item.date) }) { handler.onOpen(item) }
			.semantics { contentDescription = description }
			.focusRing(transition, TileShape, 14.px, FocusGlow.Card),
	)
}

private val TileShape = RoundedCornerShape(14.px)

@Composable
private fun TileContent(item: CalendarItem, source: CalendarSource?, dates: CalendarDates, modifier: Modifier) {
	val colors = CrackflixTheme.colors
	Box(modifier.clip(TileShape)) {
		Artwork(item.art, Modifier.size(TileWidth.px, TileHeight.px), tag = "2:3")
		if (source != null) {
			TintedChip(
				source.label.uppercase(),
				source.tone,
				// Keeps the badge readable on bright posters.
				Modifier.align(Alignment.TopEnd).padding(top = 9.px, end = 9.px).background(colors.ground(.45f), RoundedCornerShape(8.px)),
				height = 24,
				padding = 9,
				style = mono(500, 10, 1, .1),
				icon = source.icon,
				iconSize = 11,
			)
		}
		Column(
			Modifier
				.align(Alignment.BottomStart)
				.fillMaxWidth()
				.background(Brush.verticalGradient(0f to colors.ground(0f), .44f to colors.ground(.93f), 1f to colors.ground(.93f)))
				.padding(start = 13.px, top = 34.px, end = 13.px, bottom = 13.px),
		) {
			Text(item.title, rubik(500, 17, 1.25), maxLines = 2)
			val detail = listOfNotNull(item.subtitle, item.time?.let(dates::time)).ifEmpty { listOfNotNull(item.note) }
			if (detail.isNotEmpty()) {
				Text(detail.joinToString(" · "), mono(400, 11.5, 1, .03), Modifier.padding(top = 8.px), color = colors.ink(.5f))
			}
			if (item.status == ReleaseStatus.Downloading && item.progress != null) {
				ProgressBar(item.progress, Modifier.padding(top = 11.px).fillMaxWidth(), height = 3)
			}
			val status = item.status?.look
			if (status != null) {
				TintedChip(
					dates.upper(stringResource(status.label)),
					status.tone,
					Modifier.padding(top = 11.px),
					height = 26,
					padding = 9,
					style = mono(500, 10, 1, .1),
					icon = status.icon,
					iconSize = 12,
				)
			}
		}
	}
}
