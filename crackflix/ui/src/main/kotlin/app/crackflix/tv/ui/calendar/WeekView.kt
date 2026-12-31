package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import java.time.LocalDate

/** The seven days of a week. [items] is null while they load. */
@Immutable
internal class WeekDays(val days: List<LocalDate>, val today: LocalDate, val items: Map<LocalDate, List<CalendarItem>>?) {
	fun itemsOf(day: LocalDate): List<CalendarItem>? = items?.let { it[day].orEmpty() }

	/** Releases of days that are over cannot be focused. */
	val slots = DaySlots(days, days.map { if (it < today) emptyList() else itemsOf(it).orEmpty() })
}

/** Seven columns of releases below the banner for tonight. */
@Composable
internal fun WeekView(
	week: WeekDays,
	tonight: CalendarItem?,
	focused: () -> CalendarItem?,
	place: CalendarPlace,
	handler: ReleaseHandler,
	onExit: (Move) -> Boolean,
) {
	val slots = week.slots
	val page = rememberFocusGroup("content", listOf(Tonight.takeIf { tonight != null }, Days.takeIf { !slots.isEmpty }))
	val group = rememberReleaseGroup(Days, slots, place, handler, owner = null)
	Box(Modifier.fillMaxSize().focusGroup(page, FocusLayout.Column, onExit)) {
		val pill = Modifier.padding(start = 144.px, end = 56.px, top = 192.px)
		when {
			tonight != null -> TonightBanner(tonight, page, Tonight, handler, pill)
			week.items != null && slots.isEmpty -> PastWeekPill(pill)
			else -> FocusedReleasePill(focused() ?: slots.closestTo(place.date, place.position), handler, pill)
		}
		DayColumns(
			week,
			group,
			handler,
			Modifier.padding(start = 144.px, top = 296.px).focusItem(page, Days, group).releaseGroup(group, slots, handler),
		)
	}
}

private const val Tonight = "tonight"
private const val Days = "days"

@Composable
private fun DayColumns(week: WeekDays, group: FocusGroup, handler: ReleaseHandler, modifier: Modifier) {
	val density = LocalDensity.current
	val states = List(DaySlots.Columns) { rememberLazyListState() }
	val scrollers = states.map { state -> rememberPivotScroller(state) { index -> with(density) { (index * TilePitch).px.toPx() } } }
	SideEffect {
		group.onReveal = { index ->
			val (day, position) = week.slots.slotAt(index)
			with(density) { scrollers[day].scrollTo((position * TilePitch).px.toPx(), ColumnHeight.px.toPx()) }
		}
	}
	Row(modifier, Arrangement.spacedBy(14.px)) {
		week.days.forEachIndexed { index, day -> key(day) { DayColumn(day, week, states[index], group, handler) } }
	}
}

@Composable
private fun DayColumn(day: LocalDate, week: WeekDays, state: LazyListState, group: FocusGroup, handler: ReleaseHandler) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(20.px)
	val isToday = day == week.today
	val isPast = day < week.today
	val items = week.itemsOf(day)
	Box(
		Modifier
			.size(233.px, ColumnHeight.px)
			.alpha(if (isPast) .45f else 1f)
			.clip(shape)
			.background(if (isToday) colors.chipCyan.border.copy(alpha = .07f) else colors.lift(.035f))
			.border(1.px, if (isToday) colors.chipCyan.border else colors.lift(.07f), shape),
	) {
		DayHeader(day, isToday, items?.size, handler.dates, Modifier.padding(start = 17.px, top = 17.px).width(199.px))
		val list = Modifier.padding(top = ListTop.px).fillMaxSize()
		when {
			items == null -> Column(list.padding(start = 17.px, top = 13.px), Arrangement.spacedBy(12.px)) { repeat(2) { PlaceholderTile() } }
			items.isEmpty() -> EmptyDay(Modifier.padding(start = 17.px, top = (ListTop + 13).px))
			else -> {
				LazyColumn(
					list,
					state,
					contentPadding = PaddingValues(start = 17.px, top = 13.px, bottom = 16.px),
					verticalArrangement = Arrangement.spacedBy(12.px),
					userScrollEnabled = false,
				) {
					items(items, key = { it.id }) { ReleaseTile(it, handler, if (isPast) null else group) }
				}
				HiddenBelow(items.size, state)
			}
		}
	}
}

@Composable
private fun DayHeader(day: LocalDate, isToday: Boolean, count: Int?, dates: CalendarDates, modifier: Modifier) {
	val colors = CrackflixTheme.colors
	val spoken = dates.spoken(day)
	Column(modifier.clearAndSetSemantics { contentDescription = spoken; heading() }) {
		Row(Modifier.height(34.px), Arrangement.spacedBy(9.px)) {
			Text(
				dates.upper(dates.weekday(day)),
				mono(600, 13, 1, .16),
				Modifier.alignByBaseline(),
				color = if (isToday) colors.chipCyan.text else colors.ink(.44f),
			)
			Text(
				day.dayOfMonth.toString(),
				rubik(600, 30, 1, -.01),
				Modifier.alignByBaseline(),
				color = colors.ink(if (isToday) 1f else .8f),
			)
			Spacer(Modifier.weight(1f))
			if (isToday) {
				TodayBadge(20, 8, 6, 10, Modifier.alignByBaseline())
			} else if (count != null) {
				Text(if (count > 0) count.toString() else "—", mono(400, 13), Modifier.alignByBaseline(), color = colors.ink(.34f))
			}
		}
		Box(
			Modifier
				.padding(top = 12.px)
				.fillMaxWidth()
				.height(3.px)
				.background(if (isToday) TodayLine else SolidColor(colors.lift(.09f)), RoundedCornerShape(2.px)),
		)
	}
}

@Composable
private fun EmptyDay(modifier: Modifier) {
	val colors = CrackflixTheme.colors
	val line = colors.lift(.1f)
	Column(
		modifier.size(TileWidth.px, TileHeight.px).drawBehind {
			val dash = PathEffect.dashPathEffect(floatArrayOf(3.px.toPx(), 3.px.toPx()))
			drawRoundRect(line, cornerRadius = CornerRadius(14.px.toPx()), style = Stroke(1.px.toPx(), pathEffect = dash))
		},
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(12.px, Alignment.CenterVertically),
	) {
		Icon(CrackflixIcons.Moon, 24.px, tint = colors.ink(.3f))
		Text(stringResource(R.string.crackflix_calendar_nothing_scheduled), rubik(400, 14), color = colors.ink(.3f))
	}
}

@Composable
private fun PlaceholderTile() {
	Box(
		Modifier
			.size(TileWidth.px, TileHeight.px)
			.clip(RoundedCornerShape(14.px))
			.background(CrackflixTheme.colors.lift(.035f))
			.background(rememberStripes()),
	)
}

/** Tells how many releases are below the last one in view. Two fit, and today has no count beside its date. */
@Composable
private fun BoxScope.HiddenBelow(count: Int, state: LazyListState) {
	val colors = CrackflixTheme.colors
	val hidden by remember(state, count) {
		derivedStateOf {
			val layout = state.layoutInfo
			val last = layout.visibleItemsInfo.lastOrNull { it.offset + it.size <= layout.viewportEndOffset }
			if (last == null) 0 else count - 1 - last.index
		}
	}
	if (hidden <= 0) return
	val shape = RoundedCornerShape(12.px)
	Row(
		Modifier
			.align(Alignment.BottomEnd)
			.padding(end = 28.px, bottom = 5.px)
			.background(colors.modal, shape)
			.border(1.px, colors.lift(.16f), shape)
			.padding(horizontal = 10.px)
			.height(24.px)
			.clearAndSetSemantics {},
		horizontalArrangement = Arrangement.spacedBy(5.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text("+$hidden", mono(500, 12), color = colors.ink(.8f))
		Icon(CrackflixIcons.ChevronDown, 13.px, tint = colors.ink(.8f))
	}
}

private const val ColumnHeight = 710

/** Top of the list inside a column: releases disappear right below the line under the date. */
private const val ListTop = 67

internal const val TileWidth = 201
internal const val TileHeight = 301
private const val TilePitch = TileHeight + 12
