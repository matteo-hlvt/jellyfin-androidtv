package app.crackflix.tv.ui.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.LocalScreenFocus
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import java.time.LocalDate

/** Where focus starts on the page: the release at [position] of [date], or the closest one to it. */
@Immutable
internal data class CalendarPlace(val date: LocalDate, val position: Int)

/** What the week and the month need to draw releases and to report what happens to them. */
@Immutable
internal class ReleaseHandler(
	val dates: CalendarDates,
	private val sources: List<CalendarSource>,
	val onFocus: (CalendarItem, position: Int) -> Unit,
	val onOpen: (CalendarItem) -> Unit,
	/** Shows a list of everything on one day. */
	val onShowDay: (LocalDate) -> Unit,
) {
	fun sourceOf(item: CalendarItem): CalendarSource? = sources.firstOrNull { it.id == item.source }
}

/** Remembers the focus group for the releases in [slots]. It starts at [place] and returns there when the focused release is gone. */
@Composable
internal fun rememberReleaseGroup(
	id: String,
	slots: DaySlots,
	place: CalendarPlace,
	handler: ReleaseHandler,
	owner: ScreenFocus? = LocalScreenFocus.current,
): FocusGroup {
	val start = slots.closestTo(place.date, place.position)?.id
	val group = rememberFocusGroup(id, slots.keys, initialKey = start, owner = owner)
	SideEffect {
		if (start != null && group.lastKey != null && group.lastKey !in slots.keys) group.remember(start)
	}
	val currentSlots by rememberUpdatedState(slots)
	val currentHandler by rememberUpdatedState(handler)
	LaunchedEffect(group) {
		snapshotFlow { group.focusedKey }.collect { key ->
			val slot = currentSlots.slotOf(key) ?: return@collect
			currentSlots.itemAt(slot)?.let { currentHandler.onFocus(it, slot.position) }
		}
	}
	return group
}

/** Moves focus between days and within a day, and lists the focused day on MENU. */
@Composable
internal fun Modifier.releaseGroup(
	group: FocusGroup,
	slots: DaySlots,
	handler: ReleaseHandler,
	onExit: (Move) -> Boolean = { false },
): Modifier {
	val direction = LocalLayoutDirection.current
	return onKeyEvent { event ->
		val slot = slots.slotOf(group.focusedKey)
		val item = if (event.key == Key.Menu && slot != null) slots.itemAt(slot) else null
		if (item != null && event.type == KeyEventType.KeyDown) handler.onShowDay(item.date)
		item != null
	}.focusGroup(group, FocusLayout.Grid(DaySlots.Columns)) { move ->
		val target = slots.neighbour(group.currentIndex, move, direction)
		if (target != null) group.focus(target.id) else onExit(move)
	}
}
