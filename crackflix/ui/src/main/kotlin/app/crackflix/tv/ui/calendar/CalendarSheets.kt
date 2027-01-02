package app.crackflix.tv.ui.calendar

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.rememberFocusGroup
import java.time.LocalDate

/** Everything on one day. The month has room for two releases a day, this list for all of them. */
@Composable
internal fun DaySheet(day: LocalDate, items: List<CalendarItem>, handler: ReleaseHandler, onDismiss: () -> Unit) {
	OptionSheet(
		title = handler.dates.spoken(day),
		kicker = pluralStringResource(R.plurals.crackflix_calendar_releases, items.size, items.size),
		options = items.map { item ->
			Option(
				id = item.id,
				label = item.title,
				detail = listOfNotNull(item.time?.let(handler.dates::time), item.subtitle ?: item.note).joinToString(" · ").ifEmpty { null },
				value = statusText(item),
				icon = handler.sourceOf(item)?.icon,
			)
		},
		onSelect = { id ->
			onDismiss()
			items.firstOrNull { it.id == id }?.let(handler.onOpen)
		},
		onDismiss = onDismiss,
		width = 760,
	)
}

/** Switches sources and download states on and off. Every change applies at once. */
@Composable
internal fun FilterSheet(filter: CalendarFilter, sources: List<CalendarSource>, onFilter: (CalendarFilter) -> Unit, onDismiss: () -> Unit) {
	val options = sources.map { Option(SourcePrefix + it.id, it.label, icon = it.icon, toggled = it.id !in filter.hiddenSources) } +
		filter.statuses.map { Option(it.name, stringResource(it.look.label), icon = it.look.icon, toggled = it !in filter.hiddenStatuses) }
	OptionSheet(
		title = stringResource(R.string.crackflix_calendar_filters),
		options = options,
		onSelect = { id ->
			val status = filter.statuses.firstOrNull { it.name == id }
			onFilter(
				if (status != null) filter.copy(hiddenStatuses = filter.hiddenStatuses.toggle(status))
				else filter.copy(hiddenSources = filter.hiddenSources.toggle(id.removePrefix(SourcePrefix))),
			)
		},
		onDismiss = onDismiss,
		footer = { focus ->
			val hidden = filter.activeCount
			val group = rememberFocusGroup("footer", listOf("clear".takeIf { hidden > 0 }, "done"), initialKey = "done")
			DialogFooter(
				group,
				note = if (hidden > 0) pluralStringResource(R.plurals.crackflix_calendar_hidden, hidden, hidden) else null,
				onExit = { move -> move == Move.Up && focus.focus("list") },
			) {
				SecondaryButton(stringResource(R.string.crackflix_calendar_show_all), group, "clear", enabled = hidden > 0) {
					onFilter(filter.cleared())
				}
				PrimaryButton(stringResource(R.string.crackflix_calendar_done), group, "done", onPress = onDismiss)
			}
		},
	)
}

/** Keeps the ids of sources apart from those of the states. */
private const val SourcePrefix = "source-"

private fun <T> Set<T>.toggle(value: T): Set<T> = if (value in this) this - value else this + value
