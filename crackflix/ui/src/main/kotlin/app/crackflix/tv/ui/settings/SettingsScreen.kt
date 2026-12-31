package app.crackflix.tv.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixAccent
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything Settings shows. The content of all sections is here, so moving along the list never has to wait. */
@Immutable
data class SettingsState(
	/** Sections to list. Leave out the ones that do not apply. */
	val sections: List<SettingsSection>,
	/** Section to open with on a first visit, for shortcuts from other pages. */
	val initialSection: SettingsSectionId = SettingsSectionId.Appearance,
)

/**
 * What the user can do in Settings. Values are reported as they change, by the id of their row. The next state has to contain the
 * new value right away, because a held key builds on it.
 */
@Immutable
class SettingsActions(
	/** A section came into view. Use it to load what only that section needs. */
	val onSection: (SettingsSectionId) -> Unit = {},
	val onToggle: (id: String, checked: Boolean) -> Unit = { _, _ -> },
	val onChoose: (id: String, option: String) -> Unit = { _, _ -> },
	val onSlide: (id: String, position: Int) -> Unit = { _, _ -> },
	/** Select on an action or on the button of a usage row, after it was confirmed if it asks for that. */
	val onAction: (id: String) -> Unit = {},
	val onTheme: (isLight: Boolean) -> Unit = {},
	val onAccent: (CrackflixAccent) -> Unit = {},
	/** MENU on a row that can be reset. */
	val onReset: (id: String) -> Unit = {},
	val onUpdate: (UpdateAction) -> Unit = {},
	/** The action of a pane's notice. */
	val onNotice: (SettingsSectionId) -> Unit = {},
)

/** Settings: the list of sections on the left and the values of the selected one on the right. */
@Composable
fun SettingsScreen(state: SettingsState, actions: SettingsActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus(Sections)
	val host = LocalFocusHost.current
	var selectedId by rememberSaveable { mutableStateOf(state.initialSection) }
	val section = state.sections.firstOrNull { it.id == selectedId } ?: state.sections.firstOrNull() ?: return
	val onSection by rememberUpdatedState(actions.onSection)
	LaunchedEffect(section.id) { onSection(section.id) }

	// Handles presses while the pane that had focus has nothing to focus anymore, such as during a reload.
	FocusScreen(focus, modifier, onMove = { !focus.hasActiveItem && focus.focus(Sections) }) {
		Text(
			stringResource(R.string.crackflix_settings_title),
			CrackflixType.PageTitle,
			Modifier.padding(start = 144.px, top = 56.px).semantics { heading() },
		)

		val list = rememberFocusGroup(Sections, state.sections.map { it.id.name }, homeKey = section.id.name)
		LaunchedEffect(list.focusedKey) {
			list.focusedKey?.let { selectedId = SettingsSectionId.valueOf(it) }
		}
		SectionList(state.sections, section.id, list, onEnter = { focus.focus(Pane) }, onRail = host.focusRail)
		SectionHint(Modifier.padding(start = 164.px, top = 756.px).alpha(if (list.hasFocus) 1f else 0f))

		// Each section starts at its first row and at the top.
		var isPaneFocused by remember { mutableStateOf(false) }
		Box(Modifier.fillMaxSize().onFocusChanged { isPaneFocused = it.hasFocus }) {
			key(section.id) { SettingsPaneView(section, focus, actions) }
		}
		BackHandler(isPaneFocused) { focus.focus(Sections) }
	}
}

@Composable
private fun SectionList(
	sections: List<SettingsSection>,
	selected: SettingsSectionId,
	group: FocusGroup,
	onEnter: () -> Boolean,
	onRail: () -> Boolean,
) {
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	Column(
		Modifier
			.padding(start = 144.px, top = 150.px)
			.width(330.px)
			.focusGroup(group, FocusLayout.Column) { move ->
				when (if (isRtl) move.mirrored() else move) {
					Move.Right -> onEnter()
					Move.Left -> onRail()
					else -> false
				}
			},
		verticalArrangement = Arrangement.spacedBy(2.px),
	) {
		sections.forEach { section ->
			SectionItem(section, section.id == selected, group) { onEnter() }
		}
	}
}

@Composable
private fun SectionItem(section: SettingsSection, isSelected: Boolean, group: FocusGroup, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(section.id.name)
	val shape = RoundedCornerShape(14.px)
	val tint = colors.ink(if (isSelected) 1f else .55f)
	Box(
		Modifier
			.fillMaxWidth()
			.height(62.px)
			.focusItem(group, section.id.name)
			.pressable(role = Role.Tab, onPress = onPress)
			.semantics { this.selected = isSelected },
	) {
		if (isSelected) {
			Box(
				Modifier
					.offset(x = (-15).px, y = 17.px)
					.size(3.px, 28.px)
					.background(CrackflixTheme.appearance.accent.tick, RoundedCornerShape(2.px)),
			)
		}
		Row(
			Modifier
				.fillMaxSize()
				.focusRing(rememberFocusTransition(focused), shape, 14.px, FocusGlow.Card)
				// The ground keeps the glow around the item from shining through its fill.
				.then(
					if (isSelected) {
						Modifier.background(colors.ground, shape).background(colors.ink(.12f), shape).border(1.px, colors.lift(.1f), shape)
					} else {
						Modifier
					},
				)
				.padding(horizontal = 21.px),
			horizontalArrangement = Arrangement.spacedBy(15.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(section.id.icon, 21.px, tint = tint)
			Text(stringResource(section.id.label), rubik(if (isSelected) 500 else 400, 18), Modifier.weight(1f), color = tint)
			section.badge?.takeIf { it > 0 }?.let { SectionBadge(it) }
		}
	}
}

@Composable
private fun SectionBadge(count: Int) {
	Box(
		Modifier
			.height(22.px)
			.widthIn(min = 22.px)
			.background(CrackflixPalette.Cyan, RoundedCornerShape(11.px))
			.padding(horizontal = 8.px),
		contentAlignment = Alignment.Center,
	) {
		Text(count.toString(), mono(600, 11), color = CrackflixPalette.OnCyan)
	}
}

/** Which keys move along the list. Shown while the list has focus. */
@Composable
private fun SectionHint(modifier: Modifier) {
	val tint = CrackflixTheme.colors.ink(.3f)
	val style = mono(400, 11.5, 1, .12)
	Row(modifier.clearAndSetSemantics {}, Arrangement.spacedBy(9.px), Alignment.CenterVertically) {
		Icon(CrackflixIcons.ChevronsUpDown, 14.px, tint = tint)
		Text(stringResource(R.string.crackflix_settings_hint_section).uppercase(), style, color = tint)
		Text("·", style, Modifier.alpha(.45f), color = tint)
		Icon(CrackflixIcons.ChevronRight, 14.px, tint = tint)
		Text(stringResource(R.string.crackflix_settings_hint_enter).uppercase(), style, color = tint)
	}
}

/** Focus region of the section list. */
internal const val Sections = "sections"

/** Focus region of the pane, whatever it shows. */
internal const val Pane = "pane"
