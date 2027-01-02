package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import java.time.LocalDate
import java.time.YearMonth

/** The six weeks around [month]. [items] is null while they load. */
@Immutable
internal class MonthDays(
	val days: List<LocalDate>,
	val month: YearMonth,
	val today: LocalDate,
	val items: Map<LocalDate, List<CalendarItem>>?,
) {
	fun itemsOf(day: LocalDate): List<CalendarItem> = items?.get(day).orEmpty()

	/** Only the releases that have a chip can be focused. The list of the day holds the others. */
	val slots = DaySlots(days, days.map { itemsOf(it).take(ChipsPerDay) })
}

private const val ChipsPerDay = 2

/** A month as a grid of days, below a pill that describes the focused release. */
@Composable
internal fun MonthView(
	month: MonthDays,
	focused: () -> CalendarItem?,
	place: CalendarPlace,
	handler: ReleaseHandler,
	onExit: (Move) -> Boolean,
) {
	val group = rememberReleaseGroup("content", month.slots, place, handler)
	Box(Modifier.fillMaxSize()) {
		FocusedReleasePill(
			focused() ?: month.slots.closestTo(place.date, place.position),
			handler,
			Modifier.padding(start = 144.px, end = 56.px, top = 192.px),
		)
		Row(Modifier.padding(start = 144.px, top = 292.px), Arrangement.spacedBy(10.px)) {
			month.days.take(DaySlots.Columns).forEach { Weekday(it, handler.dates) }
		}
		Column(
			Modifier.padding(start = 144.px, top = 328.px).releaseGroup(group, month.slots, handler, onExit),
			Arrangement.spacedBy(8.px),
		) {
			month.days.chunked(DaySlots.Columns).forEach { week ->
				Row(horizontalArrangement = Arrangement.spacedBy(10.px)) { week.forEach { DayCell(it, month, group, handler) } }
			}
		}
	}
}

@Composable
private fun Weekday(day: LocalDate, dates: CalendarDates) {
	Box(Modifier.size(237.px, 30.px).padding(start = 4.px), contentAlignment = Alignment.CenterStart) {
		Text(
			dates.upper(dates.weekday(day)),
			mono(600, 12, 1, .18),
			color = CrackflixTheme.colors.ink(if (day.isWeekend) .28f else .44f),
		)
	}
}

@Composable
private fun DayCell(day: LocalDate, month: MonthDays, group: FocusGroup, handler: ReleaseHandler) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(13.px)
	val isToday = day == month.today
	val isOutside = YearMonth.from(day) != month.month
	val items = month.itemsOf(day)
	Box(
		Modifier
			.size(237.px, 106.px)
			.clip(shape)
			.background(if (isToday) colors.chipCyan.border.copy(alpha = .08f) else colors.lift(if (isOutside) .014f else .035f))
			.border(1.px, if (isToday) colors.chipCyan.border.copy(alpha = .42f) else colors.lift(if (isOutside) .04f else .07f), shape),
	) {
		if (isToday) Box(Modifier.padding(horizontal = 1.px).padding(top = 1.px).fillMaxWidth().height(2.px).background(TodayLine))
		Column(Modifier.padding(horizontal = 11.px, vertical = 9.px)) {
			CellHeader(day, isToday, isOutside, items, group, handler.dates)
			Column(Modifier.padding(top = 4.px), Arrangement.spacedBy(8.px)) {
				items.take(ChipsPerDay).forEach { ReleaseChip(it, group, handler) }
				if (month.items == null && !isOutside) {
					Box(Modifier.fillMaxWidth().height(26.px).background(colors.lift(.04f), RoundedCornerShape(7.px)))
				}
			}
		}
	}
}

@Composable
private fun CellHeader(
	day: LocalDate,
	isToday: Boolean,
	isOutside: Boolean,
	items: List<CalendarItem>,
	group: FocusGroup,
	dates: CalendarDates,
) {
	val colors = CrackflixTheme.colors
	val spoken = dates.spoken(day)
	Row(Modifier.height(20.px), Arrangement.spacedBy(8.px), Alignment.CenterVertically) {
		Text(
			day.dayOfMonth.toString(),
			rubik(600, 17, 1, -.01),
			Modifier.clearAndSetSemantics { contentDescription = spoken; heading() },
			color = colors.ink(if (isToday) 1f else if (isOutside) .26f else .78f),
		)
		if (isToday) TodayBadge(17, 6, 5, 9)
		Spacer(Modifier.weight(1f))
		val hidden = items.size - ChipsPerDay
		if (hidden > 0) {
			val isActive by remember(group, items) { derivedStateOf { items.take(ChipsPerDay).any { it.id == group.focusedKey } } }
			val label = if (isActive) R.string.crackflix_calendar_more_hint else R.string.crackflix_calendar_more
			Text(dates.upper(stringResource(label, hidden)), mono(400, 10, 1, .08), color = colors.ink(if (isActive) .86f else .36f))
		}
	}
}

@Composable
private fun ReleaseChip(item: CalendarItem, group: FocusGroup, handler: ReleaseHandler) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(7.px)
	val source = handler.sourceOf(item)
	val tint = colors.chip(item.status?.look?.tone ?: ChipTone.Neutral)
	val focused by group.isFocused(item.id)
	val description = releaseDescription(item, source, handler.dates)
	Row(
		Modifier
			.fillMaxWidth()
			.height(26.px)
			.focusItem(group, item.id)
			.pressable(onLongPress = { handler.onShowDay(item.date) }) { handler.onOpen(item) }
			.semantics { contentDescription = description }
			.focusRing(rememberFocusTransition(focused), shape, 7.px)
			.background(tint.fill, shape)
			.border(1.px, tint.border, shape)
			.padding(horizontal = 9.px),
		horizontalArrangement = Arrangement.spacedBy(7.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (source != null) Box(Modifier.size(6.px).dot(sourceColor(source.tone), 2.px))
		Text(item.title, rubik(400, 12.5), Modifier.weight(1f), color = colors.ink(if (focused) 1f else .84f))
		val note = item.time?.let(handler.dates::time) ?: item.note
		if (note != null) Text(note, mono(400, 10, 1, .04), color = tint.text)
	}
}
