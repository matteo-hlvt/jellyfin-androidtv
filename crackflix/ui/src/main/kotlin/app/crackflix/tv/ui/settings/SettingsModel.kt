package app.crackflix.tv.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixAccent

/** The sections of Settings, in the order of the list. */
enum class SettingsSectionId(@param:StringRes internal val label: Int, internal val icon: CrackflixIcon) {
	Appearance(R.string.crackflix_settings_appearance, CrackflixIcons.Palette),
	HomeScreen(R.string.crackflix_settings_home, CrackflixIcons.LayoutDashboard),
	Playback(R.string.crackflix_settings_playback, CrackflixIcons.Play),
	Subtitles(R.string.crackflix_settings_subtitles, CrackflixIcons.Captions),
	Requests(R.string.crackflix_settings_requests, CrackflixIcons.ZoomIn),
	Server(R.string.crackflix_settings_server, CrackflixIcons.Server),
	Advanced(R.string.crackflix_settings_advanced, CrackflixIcons.SlidersHorizontal),
	Update(R.string.crackflix_settings_update, CrackflixIcons.Download),
	About(R.string.crackflix_settings_about, CrackflixIcons.Info),
}

/** One entry of the section list with everything its pane shows. */
@Immutable
data class SettingsSection(
	val id: SettingsSectionId,
	val pane: SettingsPane,
	/** Number of things that wait for the user, such as an update. Null or zero shows nothing. */
	val badge: Int? = null,
)

/**
 * The content of a section. With [end] it has two columns: a wide one and a narrow one, whose rows leave out their icon.
 */
@Immutable
data class SettingsPane(
	val groups: List<SettingsGroup> = emptyList(),
	val end: List<SettingsGroup> = emptyList(),
	/** Spans both columns above the groups. A subtitle preview stays in place while the groups scroll below it. */
	val header: SettingsBlock? = null,
	/** Shown above the groups, or in the middle of the pane when there are none. */
	val notice: Notice? = null,
	/** Shows placeholders for as long as there is nothing else to show. */
	val isLoading: Boolean = false,
	/** Replaces "Saved automatically" at the end of the footer. */
	val note: String? = null,
) {
	internal val isEmpty: Boolean get() = groups.isEmpty() && end.isEmpty() && header == null
}

/** Blocks under a common label. Rows that follow each other in a one-column pane share a panel. */
@Immutable
data class SettingsGroup(val title: String?, val blocks: List<SettingsBlock>)

/** Something a pane shows. [id] is stable and unique within the pane. */
@Immutable
sealed interface SettingsBlock {
	val id: String
}

/** A setting or action on one line. Title and detail are cut off at the end of the line, so keep them short. */
@Immutable
sealed interface SettingsRow : SettingsBlock {
	val title: String
	val detail: String?
	val icon: CrackflixIcon?

	/** A row that is not enabled is dimmed and skipped by focus. */
	val enabled: Boolean

	/** Whether MENU puts the default value back. False while the default is set. */
	val canReset: Boolean
}

/** On or off. */
data class ToggleRow(
	override val id: String,
	override val title: String,
	val checked: Boolean,
	override val detail: String? = null,
	override val icon: CrackflixIcon? = null,
	override val enabled: Boolean = true,
	override val canReset: Boolean = false,
) : SettingsRow

/** One value out of a list. Select opens the list. */
data class ChoiceRow(
	override val id: String,
	override val title: String,
	val options: List<SettingsOption>,
	/** Id of the current option. Null while it is not known, which shows a dash. */
	val selected: String?,
	override val detail: String? = null,
	override val icon: CrackflixIcon? = null,
	override val enabled: Boolean = true,
	override val canReset: Boolean = false,
	/** Whether Left and Right step through the options. Turn it off for long lists without an order, such as languages. */
	val canStep: Boolean = true,
) : SettingsRow {
	internal val selectedIndex: Int get() = options.indexOfFirst { it.id == selected }
}

/** @property detail explains the option in the list, for example that it is the default. */
@Immutable
data class SettingsOption(val id: String, val label: String, val detail: String? = null)

/** A size or amount in [steps] equal steps. [position] counts from 0. */
data class SliderRow(
	override val id: String,
	override val title: String,
	val position: Int,
	val steps: Int,
	/** The value in words. Leave it out when [detail] says it. */
	val value: String? = null,
	override val detail: String? = null,
	override val icon: CrackflixIcon? = null,
	val startIcon: CrackflixIcon? = null,
	val endIcon: CrackflixIcon? = null,
	override val enabled: Boolean = true,
	override val canReset: Boolean = false,
) : SettingsRow {
	internal val fraction: Float get() = if (steps > 1) (position / (steps - 1f)).coerceIn(0f, 1f) else 0f
}

/** Does something or opens a page. */
data class ActionRow(
	override val id: String,
	override val title: String,
	override val detail: String? = null,
	override val icon: CrackflixIcon? = null,
	/** What select does, drawn as a button at the end. Without it the row ends in an arrow. */
	val button: String? = null,
	/** Replaces the text of the button. [button] still names it in the footer and for TalkBack. */
	val buttonIcon: CrackflixIcon? = null,
	val isDestructive: Boolean = false,
	/** Asked before the action is reported. */
	val confirmation: SettingsConfirmation? = null,
	override val enabled: Boolean = true,
) : SettingsRow {
	override val canReset: Boolean get() = false
}

/** How much of something is used, with an action such as clearing it. */
data class UsageRow(
	override val id: String,
	override val title: String,
	val fraction: Float,
	/** The amounts in words: "1.2 GB / 2 GB". */
	val value: String,
	val button: String,
	override val icon: CrackflixIcon? = null,
	val confirmation: SettingsConfirmation? = null,
	/** False while there is nothing to clear. */
	override val enabled: Boolean = true,
) : SettingsRow {
	override val detail: String? get() = null
	override val canReset: Boolean get() = false
}

/** A question before something that cannot be undone. The dialog starts on Cancel. */
@Immutable
data class SettingsConfirmation(val title: String, val message: String, val confirm: String)

/** A table of read-only values. Split long tables over several groups: a table should fit on the screen. */
data class FactsBlock(override val id: String, val facts: List<SettingsFact>) : SettingsBlock

/** @property isGood shows the value in green with a check mark, for a component that is up to date or reachable. */
@Immutable
data class SettingsFact(val label: String, val value: String, val isGood: Boolean = false)

/** The two themes as small pages. */
data class ThemeBlock(override val id: String, val isLight: Boolean) : SettingsBlock

/** The accent colours. */
data class AccentBlock(override val id: String, val selected: CrackflixAccent) : SettingsBlock

/** A sample line in the chosen subtitle style, at the size it has during playback. */
data class SubtitlePreviewBlock(override val id: String, val look: SubtitleLook) : SettingsBlock

/** @property size text size in design pixels, on a screen that is 1080 high. */
@Immutable
data class SubtitleLook(
	val size: Int,
	val color: Color = Color.White,
	val background: Color = Color.Transparent,
	/** Colour of the outline. Transparent draws none. */
	val outline: Color = Color.Transparent,
	val isBold: Boolean = false,
)

/** What changed in a version. */
data class ChangesBlock(override val id: String, val changes: List<SettingsChange>) : SettingsBlock

@Immutable
data class SettingsChange(val kind: ChangeKind, val text: String, val icon: CrackflixIcon = kind.icon)

enum class ChangeKind(@param:StringRes internal val label: Int, internal val icon: CrackflixIcon, internal val tone: ChipTone) {
	New(R.string.crackflix_settings_change_new, CrackflixIcons.Sparkles, ChipTone.Cyan),
	Performance(R.string.crackflix_settings_change_performance, CrackflixIcons.Gauge, ChipTone.Green),
	Fix(R.string.crackflix_settings_change_fix, CrackflixIcons.Wrench, ChipTone.Pink),
}

/** The card at the top of the Update section. */
data class UpdateBlock(override val id: String, val status: UpdateStatus) : SettingsBlock

/** Where the app stands with updates. The facts are short and already formatted: channel, date, size, installed version. */
@Immutable
sealed interface UpdateStatus {
	val facts: List<String>

	/** [version] can be installed. */
	data class Available(val version: String, override val facts: List<String> = emptyList(), val canSkip: Boolean = true) : UpdateStatus

	data class Checking(override val facts: List<String> = emptyList()) : UpdateStatus

	data class UpToDate(val installed: String, override val facts: List<String> = emptyList()) : UpdateStatus

	/** @property fraction null while the size is not known. */
	data class Downloading(
		val version: String,
		val fraction: Float?,
		override val facts: List<String> = emptyList(),
		val canCancel: Boolean = true,
	) : UpdateStatus

	/** Downloaded. Installing closes the app. */
	data class Ready(val version: String, override val facts: List<String> = emptyList()) : UpdateStatus

	data class Installing(val version: String, override val facts: List<String> = emptyList()) : UpdateStatus

	/** @property message what went wrong and what helps. */
	data class Failed(val message: String, override val facts: List<String> = emptyList()) : UpdateStatus

	/** This build cannot update itself. */
	data class Unavailable(val installed: String, override val facts: List<String> = emptyList()) : UpdateStatus
}

/** The buttons of the update card. */
enum class UpdateAction(
	@param:StringRes internal val label: Int,
	internal val icon: CrackflixIcon?,
	internal val isPrimary: Boolean = true,
) {
	Skip(R.string.crackflix_settings_update_skip, null, isPrimary = false),
	Download(R.string.crackflix_settings_update_download, CrackflixIcons.Download),
	Cancel(R.string.crackflix_settings_update_cancel, CrackflixIcons.X, isPrimary = false),
	Install(R.string.crackflix_settings_update_install, CrackflixIcons.CircleArrowUp),
	Check(R.string.crackflix_settings_update_check, CrackflixIcons.RefreshCw, isPrimary = false),
	Retry(R.string.crackflix_settings_update_retry, CrackflixIcons.RefreshCw),
}

internal val UpdateStatus.actions: List<UpdateAction>
	get() = when (this) {
		is UpdateStatus.Available -> listOfNotNull(UpdateAction.Skip.takeIf { canSkip }, UpdateAction.Download)
		is UpdateStatus.Downloading -> listOfNotNull(UpdateAction.Cancel.takeIf { canCancel })
		is UpdateStatus.Ready -> listOf(UpdateAction.Install)
		is UpdateStatus.UpToDate -> listOf(UpdateAction.Check)
		is UpdateStatus.Failed -> listOf(UpdateAction.Retry)
		is UpdateStatus.Checking, is UpdateStatus.Installing, is UpdateStatus.Unavailable -> emptyList()
	}
