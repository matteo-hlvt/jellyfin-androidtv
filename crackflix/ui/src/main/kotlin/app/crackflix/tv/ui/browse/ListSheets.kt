package app.crackflix.tv.ui.browse

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionList
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.ToolbarItem
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.px

private const val SortSheet = "sort"
private const val FilterSheet = "filter"
private const val ViewSheet = "view"

/** Toolbar controls for what [listing] offers. Their ids name the sheet each of them opens in [ListSheet]. */
@Composable
internal fun listToolbar(listing: BrowseListing): List<ToolbarItem> = buildList {
	val field = listing.sort?.field
	if (field != null) {
		val description = stringResource(R.string.crackflix_browse_sorted_by, field.label)
		val direction = if (field.hasDirection) directionLabel(field, listing.sort.isDescending) else null
		add(ToolbarItem(SortSheet, listing.sort.icon, field.label, listOfNotNull(description, direction).joinToString()))
	}
	val filter = listing.filter
	if (filter != null) {
		val label = stringResource(R.string.crackflix_browse_filters)
		val active = filter.activeCount.takeIf { it > 0 }
		val description = active?.let { pluralStringResource(R.plurals.crackflix_browse_active_filters, it, it) }
		add(ToolbarItem(FilterSheet, CrackflixIcons.SlidersHorizontal, label, listOfNotNull(label, description).joinToString(), active))
	}
	if (listing.view.isNotEmpty()) {
		add(ToolbarItem(ViewSheet, CrackflixIcons.LayoutGrid, description = stringResource(R.string.crackflix_browse_view)))
	}
}

private val SortControl.icon: CrackflixIcon
	get() = when {
		field?.isAlphabetical == true -> if (isDescending) CrackflixIcons.ArrowUpAZ else CrackflixIcons.ArrowDownAZ
		field?.hasDirection == false -> CrackflixIcons.ArrowDownUp
		else -> if (isDescending) CrackflixIcons.ArrowDownWideNarrow else CrackflixIcons.ArrowUpNarrowWide
	}

@Composable
private fun directionLabel(field: SortField, isDescending: Boolean): String =
	if (isDescending) field.descending ?: stringResource(R.string.crackflix_browse_descending)
	else field.ascending ?: stringResource(R.string.crackflix_browse_ascending)

/** The sheet behind the toolbar control [id], if one is open. */
@Composable
internal fun ListSheet(id: String?, listing: BrowseListing, actions: BrowseActions, onDismiss: () -> Unit) {
	when (id) {
		SortSheet -> listing.sort?.let { SortSheet(it, actions.onSort, onDismiss) }
		FilterSheet -> listing.filter?.let { FilterSheet(it, actions.onFilter, onDismiss) }
		ViewSheet -> ViewSheet(listing.view, actions.onView, onDismiss)
	}
}

/** Choosing a field or a direction applies it and closes the sheet. */
@Composable
private fun SortSheet(sort: SortControl, onSort: (SortControl) -> Unit, onDismiss: () -> Unit) {
	fun choose(next: SortControl) {
		onDismiss()
		if (next != sort) onSort(next)
	}

	val field = sort.field
	OptionSheet(
		title = stringResource(R.string.crackflix_browse_sort_by),
		options = sort.fields.map { Option(it.id, it.label) },
		selected = setOf(sort.selected),
		onSelect = { choose(sort.by(it)) },
		onDismiss = onDismiss,
		footer = if (field?.hasDirection != true) null else ({ focus ->
			val directions = listOf(
				Option(Ascending, stringResource(R.string.crackflix_browse_ascending), field.ascending, icon = CrackflixIcons.ArrowUp),
				Option(Descending, stringResource(R.string.crackflix_browse_descending), field.descending, icon = CrackflixIcons.ArrowDown),
			)
			Kicker(stringResource(R.string.crackflix_browse_order), Modifier.padding(top = 20.px, bottom = 8.px))
			OptionList(
				options = directions,
				group = rememberFocusGroup("footer", directions.map { it.id }),
				selected = setOf(if (sort.isDescending) Descending else Ascending),
				onExit = { move -> move == Move.Up && focus.focus("list") },
				onSelect = { choose(sort.copy(isDescending = it == Descending)) },
			)
		}),
	)
}

private const val Ascending = "ascending"
private const val Descending = "descending"

/** Every change applies at once, so closing the sheet in any way keeps it. */
@Composable
private fun FilterSheet(filter: FilterControl, onFilter: (FilterControl) -> Unit, onDismiss: () -> Unit) {
	var openGroup by rememberSaveable { mutableStateOf<String?>(null) }
	val any = stringResource(R.string.crackflix_browse_any)
	OptionSheet(
		title = stringResource(R.string.crackflix_browse_filters),
		options = filter.toggles.map { Option(it.id, it.label, toggled = it.isOn) } + filter.groups.map { it.asOption(any) },
		onSelect = { id -> if (filter.groups.any { it.id == id }) openGroup = id else onFilter(filter.toggle(id)) },
		onDismiss = onDismiss,
		modifier = Modifier.hiddenWhile(openGroup != null),
		footer = { focus ->
			val active = filter.activeCount
			val group = rememberFocusGroup("footer", listOf("clear".takeIf { active > 0 }, "show"), initialKey = "show")
			DialogFooter(
				group,
				note = when {
					active == 0 -> null
					filter.resultCount == 0 -> stringResource(R.string.crackflix_browse_no_results_title)
					else -> pluralStringResource(R.plurals.crackflix_browse_active_filters, active, active)
				},
				onExit = { move -> move == Move.Up && focus.focus("list") },
			) {
				SecondaryButton(stringResource(R.string.crackflix_browse_clear), group, "clear", enabled = active > 0) {
					onFilter(filter.cleared())
				}
				val results = filter.resultCount?.takeIf { it > 0 }
				PrimaryButton(
					if (results == null) stringResource(R.string.crackflix_browse_show_results)
					else pluralStringResource(R.plurals.crackflix_browse_show_count, results, results),
					group,
					"show",
					onPress = onDismiss,
				)
			}
		},
	)
	filter.groups.firstOrNull { it.id == openGroup }?.let { group ->
		ChoiceSheet(
			group = group,
			kicker = stringResource(R.string.crackflix_browse_filters),
			onChange = { onFilter(filter.with(it)) },
			onDismiss = { openGroup = null },
			none = any,
		)
	}
}

/** Goes straight to the choices when there is only one thing to choose. */
@Composable
private fun ViewSheet(groups: List<ChoiceGroup>, onView: (groupId: String, choiceId: String) -> Unit, onDismiss: () -> Unit) {
	val title = stringResource(R.string.crackflix_browse_view)
	var openGroup by rememberSaveable { mutableStateOf<String?>(null) }
	if (groups.size > 1) {
		OptionSheet(
			title = title,
			options = groups.map { it.asOption(null) },
			onSelect = { openGroup = it },
			onDismiss = onDismiss,
			modifier = Modifier.hiddenWhile(openGroup != null),
		)
	}
	val group = if (groups.size == 1) groups.first() else groups.firstOrNull { it.id == openGroup } ?: return
	ChoiceSheet(
		group = group,
		kicker = title,
		onChange = { changed -> changed.selected.firstOrNull()?.let { onView(group.id, it) } },
		onDismiss = { if (groups.size == 1) onDismiss() else openGroup = null },
	)
}

/** Sheets are translucent, so the one below would shine through. It stays composed to keep its focus. */
private fun Modifier.hiddenWhile(isCovered: Boolean) = if (isCovered) alpha(0f) else this

/** A group as a row that opens its choices, with the current ones as its value. */
private fun ChoiceGroup.asOption(none: String?) = Option(
	id = id,
	label = label,
	value = choices.filter { it.id in selected }.joinToString { it.label }.ifEmpty { none },
	hasMore = true,
	enabled = choices.isNotEmpty(),
)

/**
 * The choices of one group. A single choice closes the sheet, several are switched one by one.
 *
 * @param none label of an extra first row that removes the selection.
 */
@Composable
private fun ChoiceSheet(
	group: ChoiceGroup,
	kicker: String,
	onChange: (ChoiceGroup) -> Unit,
	onDismiss: () -> Unit,
	none: String? = null,
) {
	val options = group.choices.map { Option(it.id, it.label, it.detail, enabled = it.enabled) }
	OptionSheet(
		title = group.label,
		kicker = kicker,
		options = if (none != null) listOf(Option(None, none)) + options else options,
		selected = group.selected.ifEmpty { setOf(None) },
		onSelect = { id ->
			if (!group.isMultiple) onDismiss()
			onChange(if (id == None) group.copy(selected = emptySet()) else group.choose(id))
		},
		onDismiss = onDismiss,
		footer = if (!group.isMultiple) null else ({ focus ->
			val buttons = rememberFocusGroup("footer", listOf("done"))
			val count = group.selected.size
			DialogFooter(
				buttons,
				note = if (count > 0) stringResource(R.string.crackflix_browse_selected, count) else null,
				onExit = { move -> move == Move.Up && focus.focus("list") },
			) { PrimaryButton(stringResource(R.string.crackflix_browse_done), buttons, "done", onPress = onDismiss) }
		}),
	)
}

private const val None = "\u0000none"
