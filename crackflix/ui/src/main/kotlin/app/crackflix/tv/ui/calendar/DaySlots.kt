package app.crackflix.tv.ui.calendar

import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.focus.Move
import java.time.LocalDate

/** A release by its place: the day, counted from the first one shown, and its position within that day. */
internal data class DaySlot(val day: Int, val position: Int)

/**
 * Arranges the releases of a week or month as one grid of focus keys with seven columns. Every week takes as many rows as the
 * busiest day needs, so a move to an empty slot has to look for the closest release with [neighbour].
 *
 * @param targets the releases of each of [days] that can take focus.
 */
internal class DaySlots(private val days: List<LocalDate>, private val targets: List<List<CalendarItem>>) {
	private val rows = targets.maxOfOrNull { it.size }?.coerceAtLeast(1) ?: 1

	val keys: List<String?> = List(days.size * rows) { index ->
		val slot = slotAt(index)
		targets[slot.day].getOrNull(slot.position)?.id
	}

	val isEmpty: Boolean get() = targets.all { it.isEmpty() }

	fun slotAt(index: Int): DaySlot {
		val row = index / Columns
		return DaySlot(row / rows * Columns + index % Columns, row % rows)
	}

	fun itemAt(slot: DaySlot): CalendarItem? = targets.getOrNull(slot.day)?.getOrNull(slot.position)

	fun slotOf(id: String?): DaySlot? = keys.indexOf(id).takeIf { id != null && it >= 0 }?.let(::slotAt)

	/** The release to start on: on [date] or the next day that has any, else on the last day before it. */
	fun closestTo(date: LocalDate, position: Int): CalendarItem? {
		val filled = days.indices.filter { targets[it].isNotEmpty() }
		val day = filled.firstOrNull { days[it] >= date } ?: filled.lastOrNull() ?: return null
		return clamped(day, position)
	}

	/** Where [move] leads from the release at [index]. Days without releases are skipped. */
	fun neighbour(index: Int, move: Move, direction: LayoutDirection): CalendarItem? {
		if (index < 0) return null
		val (day, position) = slotAt(index)
		val forward = if (direction == LayoutDirection.Rtl) Move.Left else Move.Right
		val firstOfWeek = day - day % Columns
		return when (move) {
			Move.Down -> itemAt(DaySlot(day, position + 1)) ?: (day + Columns..days.lastIndex step Columns).firstItem { 0 }
			Move.Up -> itemAt(DaySlot(day, position - 1)) ?: (day - Columns downTo 0 step Columns).firstItem { targets[it].lastIndex }
			forward -> (day + 1..<firstOfWeek + Columns).firstItem { position }
			else -> (day - 1 downTo firstOfWeek).firstItem { position }
		}
	}

	private fun IntProgression.firstItem(position: (day: Int) -> Int): CalendarItem? =
		firstOrNull { targets[it].isNotEmpty() }?.let { clamped(it, position(it)) }

	private fun clamped(day: Int, position: Int): CalendarItem = targets[day].let { it[position.coerceIn(it.indices)] }

	companion object {
		const val Columns = 7
	}
}
