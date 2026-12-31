package app.crackflix.tv.ui.browse

import androidx.compose.runtime.Immutable

/** A property a list can be sorted by. */
@Immutable
data class SortField(
	val id: String,
	val label: String,
	/** What the two directions mean for this field: "A to Z", "Oldest first". Shown as an explanation under each. */
	val ascending: String? = null,
	val descending: String? = null,
	/** Direction that applies when the user picks this field, such as newest first for dates. */
	val startsDescending: Boolean = false,
	/** False for orders without a direction, such as random. */
	val hasDirection: Boolean = true,
	/** Picks the icon with letters for the toolbar. */
	val isAlphabetical: Boolean = false,
)

/** The order of a list and the orders it offers. */
@Immutable
data class SortControl(
	val fields: List<SortField>,
	val selected: String,
	val isDescending: Boolean = false,
) {
	val field: SortField? get() = fields.firstOrNull { it.id == selected }

	/** Sorts by [fieldId]. Another field starts in its own direction. */
	fun by(fieldId: String): SortControl =
		if (fieldId == selected) this
		else copy(selected = fieldId, isDescending = fields.any { it.id == fieldId && it.startsDescending })
}

/** One value of a [ChoiceGroup]. */
@Immutable
data class Choice(val id: String, val label: String, val detail: String? = null, val enabled: Boolean = true)

/** A property with a fixed set of values, such as the genre of a movie or the number of posters per row. */
@Immutable
data class ChoiceGroup(
	val id: String,
	val label: String,
	val choices: List<Choice>,
	val selected: Set<String> = emptySet(),
	val isMultiple: Boolean = false,
) {
	/** Selects [choiceId], or deselects it in a group that allows several. */
	fun choose(choiceId: String): ChoiceGroup = when {
		!isMultiple -> copy(selected = setOf(choiceId))
		choiceId in selected -> copy(selected = selected - choiceId)
		else -> copy(selected = selected + choiceId)
	}
}

/** A filter that is on or off, such as "Unwatched only". */
@Immutable
data class FilterToggle(val id: String, val label: String, val isOn: Boolean = false)

/** The filters of a list. Every change applies at once. */
@Immutable
data class FilterControl(
	val toggles: List<FilterToggle> = emptyList(),
	/** Genres, years, resolution and the like. Without a selection a group does not filter. */
	val groups: List<ChoiceGroup> = emptyList(),
	/** How many items pass the filters, once known. */
	val resultCount: Int? = null,
) {
	/** Number of toggles that are on and values that are selected. */
	val activeCount: Int get() = toggles.count { it.isOn } + groups.sumOf { it.selected.size }

	fun toggle(id: String): FilterControl =
		copy(toggles = toggles.map { if (it.id == id) it.copy(isOn = !it.isOn) else it }, resultCount = null)

	/** Replaces the group with the id of [group]. */
	fun with(group: ChoiceGroup): FilterControl =
		copy(groups = groups.map { if (it.id == group.id) group else it }, resultCount = null)

	fun cleared(): FilterControl = FilterControl(toggles.map { it.copy(isOn = false) }, groups.map { it.copy(selected = emptySet()) })
}

/** Identifies the order and the filters of a list. When it changes, the list starts again from the top. */
internal val BrowseListing.orderKey: String
	get() = buildString {
		if (sort != null) append(sort.selected, if (sort.isDescending) '-' else '+')
		filter?.toggles?.filter { it.isOn }?.joinTo(this, ",", "|") { it.id }
		filter?.groups?.filter { it.selected.isNotEmpty() }?.forEach { append('|', it.id, it.selected.sorted()) }
	}
