package app.crackflix.tv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.Toggle
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixColors
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** A setting or action: icon, title and detail at the start, the value or control at the end. */
@Composable
internal fun SettingRow(content: UnitContent.Row, group: FocusGroup, modifier: Modifier = Modifier, onPress: () -> Unit) {
	val row = content.row
	val style = content.style
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(row.id)
	val shape = RoundedCornerShape(style.radius.px)
	val isDestructive = row is ActionRow && row.isDestructive
	val tint = when {
		!row.enabled -> colors.ink(.28f)
		isDestructive -> colors.warning
		else -> colors.ink()
	}
	Box(modifier) {
		Row(
			Modifier
				.fillMaxWidth()
				.fillMaxHeight()
				.rowControl(row, group, onPress)
				.focusRing(rememberFocusTransition(focused), shape, style.radius.px)
				.then(if (style != RowStyle.Panel) Modifier.card(shape, isDestructive && row.enabled) else Modifier)
				.padding(horizontal = style.padding.px),
			horizontalArrangement = Arrangement.spacedBy(if (style == RowStyle.Narrow) 18.px else 24.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Row(Modifier.weight(1f), Arrangement.spacedBy(if (style == RowStyle.Narrow) 14.px else 16.px), Alignment.CenterVertically) {
				row.icon?.let { Icon(it, 20.px, tint = if (row.enabled && !isDestructive) colors.ink(.5f) else tint) }
				Column(Modifier.weight(1f), Arrangement.spacedBy(8.px)) {
					Text(row.title, rubik(500, style.title), color = tint)
					row.detail?.let { Text(it, rubik(400, style.detail), color = colors.ink(if (row.enabled) .48f else .22f)) }
					if (row is UsageRow) Usage(row)
				}
			}
			RowValue(row, style, focused)
		}
		if (content.hasDivider) {
			Box(
				Modifier
					.align(Alignment.BottomCenter)
					.offset(y = 1.px)
					.padding(horizontal = 1.px)
					.fillMaxWidth()
					.height(1.px)
					.background(colors.lift(.07f)),
			)
		}
	}
}

@Composable
private fun Modifier.rowControl(row: SettingsRow, group: FocusGroup, onPress: () -> Unit): Modifier {
	if (!row.enabled) return semantics(mergeDescendants = true) { disabled() }
	val unknown = stringResource(R.string.crackflix_settings_value_unknown)
	return focusItem(group, row.id)
		.pressable(role = if (row is ToggleRow) Role.Switch else Role.Button, onPress = onPress)
		.semantics(mergeDescendants = true) {
			when (row) {
				is ToggleRow -> toggleableState = if (row.checked) ToggleableState.On else ToggleableState.Off
				is ChoiceRow -> stateDescription = row.options.getOrNull(row.selectedIndex)?.label ?: unknown
				is SliderRow -> stateDescription = row.value ?: row.detail ?: "${row.position + 1} / ${row.steps}"
				is UsageRow, is ActionRow -> Unit
			}
		}
}

@Composable
private fun Modifier.card(shape: Shape, isDestructive: Boolean): Modifier {
	val colors = CrackflixTheme.colors
	return if (isDestructive) {
		background(colors.warning.copy(alpha = .08f), shape).border(1.px, colors.warning.copy(alpha = .26f), shape)
	} else {
		background(colors.lift(.04f), shape).border(1.px, colors.lift(.07f), shape)
	}
}

/** Text and icon of an action that cannot be undone. */
private val CrackflixColors.warning: Color get() = if (isLight) chipRed.text else CrackflixPalette.Red

@Composable
private fun RowScope.RowValue(row: SettingsRow, style: RowStyle, focused: Boolean) {
	when (row) {
		is ToggleRow -> Toggle(row.checked, enabled = row.enabled)
		is ChoiceRow -> ChoiceValue(row, style, focused)
		is SliderRow -> SliderValue(row, style)
		is UsageRow -> RowButton(row.button, row.enabled)
		is ActionRow -> when {
			row.buttonIcon != null -> RowIconButton(row)
			row.button != null -> RowButton(row.button, row.enabled)
			else -> {
				val colors = CrackflixTheme.colors
				val tint = when {
					!row.enabled -> colors.ink(.15f)
					row.isDestructive -> colors.warning.copy(alpha = .7f)
					else -> colors.ink(.45f)
				}
				Icon(CrackflixIcons.ChevronRight, 20.px, tint = tint)
			}
		}
	}
}

/** The current option. While the row has focus, arrows show in which directions Left and Right can go. */
@Composable
private fun ChoiceValue(row: ChoiceRow, style: RowStyle, focused: Boolean) {
	val colors = CrackflixTheme.colors
	val index = row.selectedIndex
	val text = row.options.getOrNull(index)?.label ?: stringResource(R.string.crackflix_settings_value_unknown)
	val hasArrows = focused && row.steps
	Row(verticalAlignment = Alignment.CenterVertically) {
		if (hasArrows) StepArrow(isForward = false, canStep = index > 0, Modifier.padding(end = 8.px))
		Text(
			text.uppercase(),
			mono(500, if (style == RowStyle.Narrow) 15 else 16),
			Modifier.widthIn(max = if (style == RowStyle.Narrow) 190.px else 340.px),
			color = colors.ink(if (!row.enabled) .22f else if (focused) 1f else .7f),
		)
		// Drawn into the padding of the row, so the value stays where it was.
		if (hasArrows) {
			Box(Modifier.width(0.px).wrapContentWidth(Alignment.Start, unbounded = true)) {
				StepArrow(isForward = true, canStep = index < row.options.lastIndex, Modifier.offset(x = 5.px))
			}
		}
	}
}

@Composable
private fun StepArrow(isForward: Boolean, canStep: Boolean, modifier: Modifier) {
	Icon(
		if (isForward) CrackflixIcons.ChevronRight else CrackflixIcons.ChevronLeft,
		16.px,
		modifier,
		tint = CrackflixTheme.colors.ink(if (canStep) .8f else .22f),
		strokeWidth = 2.4f,
	)
}

@Composable
private fun SliderValue(row: SliderRow, style: RowStyle) {
	val colors = CrackflixTheme.colors
	val tint = colors.ink(if (row.enabled) .45f else .22f)
	Row(horizontalArrangement = Arrangement.spacedBy(18.px), verticalAlignment = Alignment.CenterVertically) {
		if (row.value != null) {
			Text(row.value.uppercase(), mono(500, 15), Modifier.widthIn(max = 160.px), color = colors.ink(if (row.enabled) .7f else .22f))
		}
		Row(
			Modifier.width(if (style == RowStyle.Narrow) 190.px else 360.px),
			horizontalArrangement = Arrangement.spacedBy(18.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (row.startIcon != null) Icon(row.startIcon, 19.px, tint = tint)
			SliderTrack(row, Modifier.weight(1f))
			if (row.endIcon != null) Icon(row.endIcon, 19.px, tint = tint)
		}
	}
}

@Composable
private fun SliderTrack(row: SliderRow, modifier: Modifier) {
	val colors = CrackflixTheme.colors
	BoxWithConstraints(modifier.height(30.px), contentAlignment = Alignment.CenterStart) {
		ProgressBar(if (row.enabled) row.fraction else 0f, Modifier.fillMaxWidth())
		if (row.enabled) {
			Box(
				Modifier
					.offset(x = maxWidth * row.fraction - 15.px)
					.size(30.px)
					.background(colors.ink(.2f), CircleShape)
					.padding(4.px)
					.background(colors.solid, CircleShape),
			)
		}
	}
}

@Composable
private fun Usage(row: UsageRow) {
	Row(Modifier.padding(top = 2.px), Arrangement.spacedBy(12.px), Alignment.CenterVertically) {
		ProgressBar(row.fraction, Modifier.width(220.px))
		Text(row.value, mono(400, 13), Modifier.weight(1f, fill = false), color = CrackflixTheme.colors.ink(.45f))
	}
}

/** Shows what select does. The row around it takes the focus. */
@Composable
private fun RowButton(text: String, enabled: Boolean) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(12.px)
	Box(
		Modifier
			.height(44.px)
			.background(colors.lift(if (enabled) .08f else .04f), shape)
			.border(1.px, colors.lift(if (enabled) .13f else .05f), shape)
			.padding(horizontal = 19.px),
		contentAlignment = Alignment.Center,
	) {
		Text(text, rubik(500, 15), Modifier.widthIn(max = 220.px), color = colors.ink(if (enabled) 1f else .22f))
	}
}

@Composable
private fun RowIconButton(row: ActionRow) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(12.px)
	Box(
		Modifier
			.size(46.px)
			.background(colors.lift(if (row.enabled) .08f else .04f), shape)
			.border(1.px, colors.lift(if (row.enabled) .13f else .05f), shape)
			.semantics { row.button?.let { contentDescription = it } },
		contentAlignment = Alignment.Center,
	) {
		row.buttonIcon?.let { Icon(it, 19.px, tint = colors.ink(if (row.enabled) 1f else .22f)) }
	}
}
