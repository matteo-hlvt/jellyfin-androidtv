package app.crackflix.tv.ui.component

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.move
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Size and colour of a [Toggle]. */
enum class ToggleStyle(internal val width: Int, internal val height: Int, internal val on: Color) {
	/** Settings. */
	Large(64, 36, CrackflixPalette.Cyan),

	/** Dialogs and player panels. */
	Small(56, 32, CrackflixPalette.Violet),
}

/** An on/off switch. It only draws the state: the row around it takes focus and select. */
@Composable
fun Toggle(checked: Boolean, modifier: Modifier = Modifier, style: ToggleStyle = ToggleStyle.Large, enabled: Boolean = true) {
	val colors = CrackflixTheme.colors
	val knob = style.height - 8
	val position by animateFloatAsState(if (checked) 1f else 0f, tween(CrackflixMotion.FocusEnter), label = "toggle")
	Box(
		modifier
			.size(style.width.px, style.height.px)
			.background(if (!enabled) colors.lift(.06f) else if (checked) style.on else colors.lift(.14f), RoundedCornerShape(20.px))
			.padding(4.px),
	) {
		Box(
			Modifier
				.offset(x = ((style.width - 8 - knob) * position).px)
				.size(knob.px)
				.background(
					when {
						!enabled -> colors.ink(.22f)
						checked || colors.isLight -> Color.White
						else -> Color.White.copy(alpha = .65f)
					},
					CircleShape,
				),
		)
	}
}

/**
 * Lets Left and Right change the value of the focused row instead of moving focus. [onChange] gets -1 or 1 and returns false when
 * there is nothing to change, in which case the press moves on to the next region.
 */
@Composable
fun Modifier.valueKeys(onChange: ((step: Int) -> Boolean)?): Modifier {
	if (onChange == null) return this
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	return onKeyEvent { event ->
		if (!event.isDown) return@onKeyEvent false
		when (event.move) {
			Move.Left -> onChange(if (isRtl) 1 else -1)
			Move.Right -> onChange(if (isRtl) -1 else 1)
			else -> false
		}
	}
}

/** Height and text size of a [ListRow]. */
enum class ListRowSize(
	internal val height: Int,
	internal val padding: Int,
	internal val radius: Int,
	internal val gap: Int,
	internal val icon: Int,
	internal val label: Int,
	internal val value: Int,
) {
	/** Dialogs. */
	Regular(64, 18, 13, 15, 20, 17, 16),

	/** Player panels. */
	Compact(56, 16, 12, 14, 19, 16, 14),
}

/** A row in a dialog or player panel: icon, label with an optional second line, and a value or control at the end. */
@Composable
fun ListRow(
	label: String,
	group: FocusGroup,
	key: String,
	modifier: Modifier = Modifier,
	size: ListRowSize = ListRowSize.Regular,
	icon: CrackflixIcon? = null,
	detail: String? = null,
	value: String? = null,
	enabled: Boolean = true,
	/** Points at the picker or page that select opens. */
	hasMore: Boolean = false,
	/** Gives the row a tint of its own, for an action among values. */
	isAccented: Boolean = false,
	stateText: String? = null,
	toggled: Boolean? = null,
	onStep: ((step: Int) -> Boolean)? = null,
	trailing: (@Composable RowScope.() -> Unit)? = null,
	onLongPress: (() -> Unit)? = null,
	onPress: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val shape = RoundedCornerShape(size.radius.px)
	val height = if (detail != null) size.height + 4 else size.height
	Row(
		modifier
			.fillMaxWidth()
			.height(height.px)
			.valueKeys(onStep.takeIf { enabled })
			.then(
				if (enabled) {
					Modifier
						.focusItem(group, key)
						.pressable(role = if (toggled != null) Role.Switch else Role.Button, onLongPress = onLongPress, onPress = onPress)
				} else {
					Modifier
				},
			)
			.semantics(mergeDescendants = true) {
				if (toggled != null) toggleableState = if (toggled) ToggleableState.On else ToggleableState.Off
				if (stateText != null) stateDescription = stateText
			}
			.focusRing(rememberFocusTransition(focused && enabled), shape, size.radius.px)
			.then(
				when {
					focused && enabled -> Modifier.background(colors.ink(.1f), shape).border(1.px, colors.lift(.14f), shape)
					isAccented -> Modifier.background(colors.chipCyan.fill, shape).border(1.px, colors.chipCyan.border, shape)
					else -> Modifier
				},
			)
			.padding(horizontal = size.padding.px),
		horizontalArrangement = Arrangement.spacedBy(size.gap.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (icon != null) {
			Icon(
				icon,
				size.icon.px,
				tint = when {
					!enabled -> colors.ink(.22f)
					focused -> if (colors.isLight) colors.chipCyan.text else CrackflixPalette.Cyan
					isAccented -> colors.chipCyan.text
					else -> colors.ink(.55f)
				},
			)
		}
		Column(Modifier.weight(1f), Arrangement.spacedBy(6.px)) {
			Text(
				label,
				rubik(if (focused) 500 else 400, size.label, 1.1),
				color = colors.ink(if (!enabled) .22f else if (focused) 1f else .84f),
			)
			if (detail != null) Text(detail, rubik(400, size.label - 3, 1.1), color = colors.ink(if (enabled) .47f else .22f))
		}
		if (value != null) {
			Text(value, rubik(400, size.value), Modifier.widthIn(max = 300.px), color = colors.ink(if (enabled) .55f else .22f))
		}
		if (trailing != null) trailing()
		if (toggled != null) Toggle(toggled, style = ToggleStyle.Small, enabled = enabled)
		if (hasMore) Icon(CrackflixIcons.ChevronRight, (size.icon - 2).px, tint = colors.ink(if (!enabled) .15f else if (focused) .5f else .35f))
	}
}

/** A thin line between groups of rows. */
@Composable
fun RowDivider(modifier: Modifier = Modifier) {
	Box(modifier.fillMaxWidth().padding(horizontal = 4.px).height(1.px).background(CrackflixTheme.colors.lift(.09f)))
}

/** A horizontal bar filled up to [fraction] with the accent gradient. */
@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Int = 6) {
	val shape = RoundedCornerShape(4.px)
	Box(modifier.height(height.px).background(CrackflixTheme.colors.lift(.14f), shape)) {
		Box(
			Modifier
				.fillMaxWidth(fraction.coerceIn(0f, 1f))
				.fillMaxHeight()
				.background(CrackflixTheme.appearance.accent.progress, shape),
		)
	}
}
