package app.crackflix.tv.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.icon
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixAccent
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything a pane shows that is not a row. */
@Composable
internal fun SettingBlock(block: SettingsBlock, unit: PaneUnit, group: FocusGroup, actions: SettingsActions, modifier: Modifier) {
	when (block) {
		is ThemeBlock -> ThemeCards(block.isLight, group, modifier, actions.onTheme)
		is AccentBlock -> AccentSwatches(block.selected, group, modifier, actions.onAccent)
		is UpdateBlock -> UpdateCard(block.status, group, modifier, actions.onUpdate)
		is FactsBlock -> FactTable(block.facts, isWide = unit.width > PaneLayout.StartWidth, modifier.readable(unit, group))
		is SubtitlePreviewBlock -> SubtitlePreview(block.look, modifier.readable(unit, group))
		// Rows and changes are placed one by one.
		is SettingsRow, is ChangesBlock -> Unit
	}
}

/** Lets content that is only for reading take focus where the layout asks for it, so it can be scrolled into view. */
@Composable
internal fun Modifier.readable(unit: PaneUnit, group: FocusGroup): Modifier {
	val key = unit.home ?: return this
	val focused by group.isFocused(key)
	return focusItem(group, key)
		.focusable()
		.focusRing(rememberFocusTransition(focused), RoundedCornerShape(ReadRadius.px), ReadRadius.px)
}

@Composable
private fun ThemeCards(isLight: Boolean, group: FocusGroup, modifier: Modifier, onTheme: (isLight: Boolean) -> Unit) {
	Row(modifier, Arrangement.spacedBy(22.px)) {
		ThemeCard(ThemeMiniature.Dark, !isLight, group, themeKey(isLight = false)) { onTheme(false) }
		ThemeCard(ThemeMiniature.Light, isLight, group, themeKey(isLight = true)) { onTheme(true) }
	}
}

@Composable
private fun ThemeCard(theme: ThemeMiniature, isSelected: Boolean, group: FocusGroup, key: String, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	Column(
		Modifier
			.width(302.px)
			.focusItem(group, key)
			.pressable(role = Role.RadioButton, onPress = onPress)
			.semantics { selected = isSelected },
		verticalArrangement = Arrangement.spacedBy(14.px),
	) {
		val shape = RoundedCornerShape(16.px)
		Box(
			Modifier
				.focusRing(rememberFocusTransition(focused), shape, 16.px, FocusGlow.Card)
				.size(302.px, 182.px)
				.clip(shape)
				.background(theme.ground)
				.border(1.px, colors.lift(.12f), shape)
				.padding(1.px),
		) {
			Box(Modifier.width(34.px).fillMaxHeight().background(theme.rail))
			Box(Modifier.offset(x = 34.px).width(1.px).fillMaxHeight().background(theme.line))
			Box(Modifier.offset(52.px, 22.px).size(130.px, 13.px).background(theme.ink.copy(alpha = .85f), RoundedCornerShape(4.px)))
			Box(Modifier.offset(52.px, 44.px).size(80.px, 8.px).background(theme.ink.copy(alpha = .3f), RoundedCornerShape(3.px)))
			Row(Modifier.offset(52.px, 74.px), Arrangement.spacedBy(9.px)) {
				theme.posters.forEach { Box(Modifier.size(52.px, 78.px).background(it, RoundedCornerShape(7.px))) }
			}
		}
		Row(Modifier.height(24.px), Arrangement.spacedBy(10.px), Alignment.CenterVertically) {
			if (isSelected) {
				Box(Modifier.size(22.px).background(CrackflixPalette.Cyan, CircleShape), contentAlignment = Alignment.Center) {
					Icon(CrackflixIcons.Check, 14.px, tint = CrackflixPalette.OnCyan, strokeWidth = 3f)
				}
			} else {
				Box(Modifier.size(24.px).border(1.5.px, colors.lift(.24f), CircleShape))
			}
			Text(
				stringResource(theme.label),
				rubik(if (isSelected) 500 else 400, 18),
				color = colors.ink(if (isSelected || focused) 1f else .7f),
			)
		}
	}
}

/** The colours of a theme card. They show that theme, whichever one is in use. */
private enum class ThemeMiniature(
	@param:StringRes val label: Int,
	val ground: Color,
	val rail: Color,
	val line: Color,
	val ink: Color,
	val posters: List<Brush>,
) {
	Dark(
		R.string.crackflix_settings_theme_dark,
		Color(0xFF0A0E18),
		Color.White.copy(alpha = .05f),
		Color.White.copy(alpha = .07f),
		Color(0xFFF4F6FB),
		listOf(
			poster(0xFF2E5A7E, 0xFF16223A),
			poster(0xFF4A3A6E, 0xFF241C3A),
			poster(0xFF7A4A32, 0xFF2E1C18),
			poster(0xFF2A5A4A, 0xFF142C24),
		),
	),
	Light(
		R.string.crackflix_settings_theme_light,
		Color(0xFFF7F7F4),
		Color(0xFF0A0E18).copy(alpha = .05f),
		Color(0xFF0A0E18).copy(alpha = .08f),
		Color(0xFF0E121A),
		listOf(
			poster(0xFF7FA8C4, 0xFF4E7590),
			poster(0xFF9A88C0, 0xFF6A5A92),
			poster(0xFFC89878, 0xFF96684C),
			poster(0xFF84B49E, 0xFF548470),
		),
	),
}

private fun poster(from: Long, to: Long): Brush = cssLinearGradient(155f, 0f to Color(from), 1f to Color(to))

@Composable
private fun AccentSwatches(selected: CrackflixAccent, group: FocusGroup, modifier: Modifier, onAccent: (CrackflixAccent) -> Unit) {
	Row(modifier, Arrangement.spacedBy(14.px), Alignment.CenterVertically) {
		CrackflixAccent.entries.forEach { accent ->
			AccentSwatch(accent, accent == selected, group) { onAccent(accent) }
		}
		Text(
			stringResource(R.string.crackflix_settings_accent_note),
			rubik(400, 16, 1.5),
			Modifier.padding(start = 12.px).widthIn(max = 300.px),
			color = CrackflixTheme.colors.ink(.5f),
			maxLines = 2,
		)
	}
}

@Composable
private fun AccentSwatch(accent: CrackflixAccent, isSelected: Boolean, group: FocusGroup, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(accentKey(accent))
	val description = stringResource(accent.label)
	val shape = RoundedCornerShape(16.px)
	Box(
		Modifier
			.size(56.px)
			.focusItem(group, accentKey(accent))
			.pressable(role = Role.RadioButton, onPress = onPress)
			.semantics {
				this.selected = isSelected
				contentDescription = description
			},
		contentAlignment = Alignment.Center,
	) {
		// The ring keeps a distance, or it would disappear against the white swatch.
		Box(Modifier.requiredSize(62.px).focusRing(rememberFocusTransition(focused), RoundedCornerShape(19.px), 19.px))
		Box(
			Modifier.size(56.px).background(accent.swatch, shape).border(1.px, colors.lift(if (colors.isLight) .14f else 0f), shape),
			contentAlignment = Alignment.Center,
		) {
			if (isSelected) Icon(CrackflixIcons.Check, 24.px, tint = CrackflixPalette.OnCyan, strokeWidth = 3f)
		}
	}
}

private val CrackflixAccent.label: Int
	get() = when (this) {
		CrackflixAccent.Aurora -> R.string.crackflix_settings_accent_aurora
		CrackflixAccent.Cyan -> R.string.crackflix_settings_accent_cyan
		CrackflixAccent.Green -> R.string.crackflix_settings_accent_green
		CrackflixAccent.Amber -> R.string.crackflix_settings_accent_amber
		CrackflixAccent.Pink -> R.string.crackflix_settings_accent_pink
		CrackflixAccent.White -> R.string.crackflix_settings_accent_white
	}

@Composable
private fun FactTable(facts: List<SettingsFact>, isWide: Boolean, modifier: Modifier) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(ReadRadius.px)
	Column(
		modifier
			.background(colors.lift(.04f), shape)
			.border(1.px, colors.lift(.08f), shape)
			.padding(horizontal = if (isWide) 27.px else 23.px, vertical = 11.px),
	) {
		facts.forEach { fact ->
			Row(
				Modifier.fillMaxWidth().height(40.px).semantics(mergeDescendants = true) {},
				verticalAlignment = Alignment.CenterVertically,
			) {
				// Across the full width the value would be too far away to see which label it belongs to.
				val label = if (isWide) Modifier.width(320.px) else Modifier.widthIn(max = 220.px)
				Text(fact.label.uppercase(), mono(400, 13, 1, .1), label.padding(end = 20.px), color = colors.ink(.38f))
				Text(
					fact.value,
					mono(400, 13),
					Modifier.weight(1f, fill = !isWide || !fact.isGood),
					color = if (fact.isGood) colors.chipGreen.text else colors.ink(.82f),
					align = if (isWide) TextAlign.Start else TextAlign.End,
				)
				if (fact.isGood) {
					Icon(CrackflixIcons.Check, 13.px, Modifier.padding(start = 7.px), tint = colors.chipGreen.text, strokeWidth = 2.6f)
				}
			}
		}
	}
}

/** One line of "What's new". */
@Composable
internal fun ChangeCard(change: SettingsChange, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val chip = colors.chip(change.kind.tone)
	val shape = RoundedCornerShape(14.px)
	Row(
		modifier
			.background(colors.lift(.04f), shape)
			.border(1.px, colors.lift(.07f), shape)
			.padding(horizontal = 25.px)
			.semantics(mergeDescendants = true) {},
		horizontalArrangement = Arrangement.spacedBy(18.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(Modifier.size(38.px).background(chip.fill, RoundedCornerShape(11.px)), contentAlignment = Alignment.Center) {
			Icon(change.icon, 18.px, tint = if (colors.isLight) chip.text else change.kind.tone.hue)
		}
		Text(change.text, rubik(400, 17, 1.4), Modifier.weight(1f), color = colors.ink(.88f), maxLines = 2)
		TintedChip(stringResource(change.kind.label).uppercase(), change.kind.tone, height = 25, radius = 7, style = mono(500, 11, 1, .1))
	}
}

private val ChipTone.hue: Color
	get() = when (this) {
		ChipTone.Green -> CrackflixPalette.Green
		ChipTone.Pink -> CrackflixPalette.Pink
		else -> CrackflixPalette.Cyan
	}

/** Tells what is wrong above settings that can still be used. */
@Composable
internal fun NoticeBanner(notice: Notice, group: FocusGroup, modifier: Modifier = Modifier, onAction: () -> Unit) {
	val colors = CrackflixTheme.colors
	val tone = colors.chipAmber
	val shape = RoundedCornerShape(ReadRadius.px)
	Row(
		modifier.background(tone.fill, shape).border(1.px, tone.border, shape).padding(start = 27.px, end = 25.px),
		horizontalArrangement = Arrangement.spacedBy(20.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(notice.kind.icon, 26.px, tint = tone.text)
		Column(Modifier.weight(1f), Arrangement.spacedBy(6.px)) {
			Text(notice.title, rubik(500, 19, 1.2))
			if (notice.message != null) Text(notice.message, rubik(400, 15, 1.4), color = colors.ink(.6f), maxLines = 2)
		}
		if (notice.action != null) SecondaryButton(notice.action, group, NoticeKey, size = ButtonSize.Small, onPress = onAction)
	}
}

private const val ReadRadius = 18
