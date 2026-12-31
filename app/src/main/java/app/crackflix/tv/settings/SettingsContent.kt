package app.crackflix.tv.settings

import androidx.annotation.StringRes
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.settings.ActionRow
import app.crackflix.tv.ui.settings.ChoiceRow
import app.crackflix.tv.ui.settings.SettingsBlock
import app.crackflix.tv.ui.settings.SettingsConfirmation
import app.crackflix.tv.ui.settings.SettingsGroup
import app.crackflix.tv.ui.settings.SettingsOption
import app.crackflix.tv.ui.settings.SettingsPane
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.SliderRow
import app.crackflix.tv.ui.settings.ToggleRow
import app.crackflix.tv.ui.settings.UpdateAction
import app.crackflix.tv.ui.settings.UsageRow
import org.jellyfin.androidtv.R
import org.jellyfin.preference.PreferenceEnum

/** One section of Settings. */
internal interface SettingsPart {
	val id: SettingsSectionId

	/**
	 * Describes the section as it is right now. This happens again after every change, so it has to be quick: anything that takes
	 * time belongs in [load]. Ids of rows are unique across all sections.
	 */
	fun SettingsContent.describe()

	/** Finds out what takes a while, each time Settings is shown. Call [update] when there is something new to show. */
	suspend fun load(update: () -> Unit) = Unit
}

/** What the user did to a row. */
internal sealed interface SettingsChange {
	data class Toggle(val checked: Boolean) : SettingsChange
	data class Choose(val option: String) : SettingsChange
	data class Slide(val position: Int) : SettingsChange
	data object Reset : SettingsChange
}

/** Collects the rows of a section together with what their changes do. */
internal class SettingsContent(val strings: Strings) {
	/** Stays in place above the rows. */
	var header: SettingsBlock? = null
	var notice: Notice? = null

	/** Number of things that wait for the user. */
	var badge: Int? = null

	/** What the buttons of the update card do. */
	var onUpdate: ((UpdateAction) -> Unit)? = null

	private val groups = mutableListOf<SettingsGroup>()
	private val endGroups = mutableListOf<SettingsGroup>()

	/** What to do for the rows that keep a value, by their id. */
	val onChange = HashMap<String, (SettingsChange) -> Unit>()

	/** What to do for the rows that do something, by their id. The others are up to the page. */
	val onAction = HashMap<String, suspend () -> Unit>()

	val pane get() = SettingsPane(groups = groups.toList(), end = endGroups.toList(), header = header, notice = notice)

	/** Adds rows under a common [title]. A group without any rows is left out. */
	fun group(@StringRes title: Int?, rows: Rows.() -> Unit) = addTo(groups, title?.let { strings[it] }, rows)

	fun group(title: String, rows: Rows.() -> Unit) = addTo(groups, title, rows)

	/** Adds rows to the narrow second column. */
	fun endGroup(@StringRes title: Int?, rows: Rows.() -> Unit) = addTo(endGroups, title?.let { strings[it] }, rows)

	private fun addTo(target: MutableList<SettingsGroup>, title: String?, rows: Rows.() -> Unit) {
		val blocks = Rows().apply(rows).blocks
		if (blocks.isNotEmpty()) target += SettingsGroup(title, blocks)
	}

	inner class Rows internal constructor() {
		val strings: Strings get() = this@SettingsContent.strings

		internal val blocks = mutableListOf<SettingsBlock>()

		/** Adds something that only shows information. */
		fun add(block: SettingsBlock) {
			blocks += block
		}

		fun toggle(
			id: String,
			value: StoredValue<Boolean>,
			@StringRes title: Int,
			@StringRes detail: Int? = null,
			icon: CrackflixIcon? = null,
			enabled: Boolean = true,
		) {
			blocks += ToggleRow(id, strings[title], value.current, detail?.let { strings[it] }, icon, enabled, canReset = !value.isDefault)
			onChange[id] = { change ->
				when (change) {
					is SettingsChange.Toggle -> value.current = change.checked
					SettingsChange.Reset -> value.reset()
					else -> Unit
				}
			}
		}

		/**
		 * One of [options].
		 *
		 * @param isKnown false while the value still has to be loaded.
		 * @param canStep whether the options have an order that makes sense to step through.
		 * @param explain what the list says about an option. Otherwise it only points out the default.
		 */
		fun <T : Any> choice(
			id: String,
			value: StoredValue<T>,
			title: String,
			options: List<T>,
			detail: String? = null,
			icon: CrackflixIcon? = null,
			enabled: Boolean = true,
			isKnown: Boolean = true,
			canStep: Boolean = true,
			explain: (T) -> String? = { null },
			label: (T) -> String,
		) {
			val default = strings[R.string.crackflix_settings_default]
			blocks += ChoiceRow(
				id = id,
				title = title,
				options = options.map { SettingsOption(it.toString(), label(it), explain(it) ?: default.takeIf { _ -> it == value.default }) },
				selected = value.current.takeIf { isKnown && it in options }?.toString(),
				detail = detail,
				icon = icon,
				enabled = enabled && isKnown,
				canReset = isKnown && !value.isDefault,
				canStep = canStep,
			)
			onChange[id] = { change ->
				when (change) {
					is SettingsChange.Choose -> options.firstOrNull { it.toString() == change.option }?.let { value.current = it }
					SettingsChange.Reset -> value.reset()
					else -> Unit
				}
			}
		}

		/** One of the values of an enum of the original client, which names them itself. */
		fun <T> choice(
			id: String,
			value: StoredValue<T>,
			@StringRes title: Int,
			options: List<T>,
			@StringRes detail: Int? = null,
			icon: CrackflixIcon? = null,
			enabled: Boolean = true,
			canStep: Boolean = true,
		) where T : Enum<T>, T : PreferenceEnum =
			choice(id, value, strings[title], options, detail?.let { strings[it] }, icon, enabled, canStep = canStep) { strings[it.nameRes] }

		/**
		 * An amount out of [steps], which go up.
		 *
		 * @param isKnown false while the value still has to be loaded.
		 */
		fun <T : Comparable<T>> slider(
			id: String,
			value: StoredValue<T>,
			title: String,
			steps: List<T>,
			detail: String? = null,
			icon: CrackflixIcon? = null,
			startIcon: CrackflixIcon? = null,
			endIcon: CrackflixIcon? = null,
			isKnown: Boolean = true,
			label: ((T) -> String)? = null,
		) {
			val current = value.current
			blocks += SliderRow(
				id = id,
				title = title,
				// The original client offers finer steps for some of these.
				position = if (isKnown) steps.indexOfLast { it <= current }.coerceAtLeast(0) else 0,
				steps = steps.size,
				value = label?.invoke(current)?.takeIf { isKnown },
				detail = detail,
				icon = icon,
				startIcon = startIcon,
				endIcon = endIcon,
				enabled = isKnown,
				canReset = isKnown && !value.isDefault,
			)
			onChange[id] = { change ->
				when (change) {
					is SettingsChange.Slide -> steps.getOrNull(change.position)?.let { value.current = it }
					SettingsChange.Reset -> value.reset()
					else -> Unit
				}
			}
		}

		/** Something to select. Without [onSelect] the page takes care of it. */
		fun action(
			id: String,
			@StringRes title: Int,
			detail: String? = null,
			icon: CrackflixIcon? = null,
			@StringRes button: Int? = null,
			buttonIcon: CrackflixIcon? = null,
			isDestructive: Boolean = false,
			confirmation: SettingsConfirmation? = null,
			enabled: Boolean = true,
			onSelect: (suspend () -> Unit)? = null,
		) {
			blocks += ActionRow(
				id = id,
				title = strings[title],
				detail = detail,
				icon = icon,
				button = button?.let { strings[it] },
				buttonIcon = buttonIcon,
				isDestructive = isDestructive,
				confirmation = confirmation,
				enabled = enabled,
			)
			onSelect?.let { onAction[id] = it }
		}

		/** How much of something is [used], with a [button] that changes that. */
		fun usage(
			id: String,
			@StringRes title: Int,
			fraction: Float,
			used: String,
			@StringRes button: Int,
			icon: CrackflixIcon? = null,
			enabled: Boolean = true,
			onSelect: suspend () -> Unit,
		) {
			blocks += UsageRow(id, strings[title], fraction, used, strings[button], icon, enabled = enabled)
			onAction[id] = onSelect
		}
	}
}

internal fun Strings.confirmation(@StringRes title: Int, @StringRes message: Int, @StringRes confirm: Int) =
	SettingsConfirmation(get(title), get(message), get(confirm))
