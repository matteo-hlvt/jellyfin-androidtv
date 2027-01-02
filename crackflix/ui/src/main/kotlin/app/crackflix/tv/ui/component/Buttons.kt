package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusHalo
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.textPx

/**
 * Dimensions of a button. As in the drawings, [height] excludes the hairline: buttons that have one are two pixels taller than the
 * primary button next to them.
 */
enum class ButtonSize(
	internal val height: Int,
	internal val radius: Int,
	internal val icon: Int,
	internal val primaryText: Int,
	internal val secondaryText: Int,
	/** Padding of a button with only text. */
	internal val padding: Int,
	internal val gap: Int,
) {
	/** Detail pages, dialogs and settings. */
	Regular(60, 15, 21, 19, 18, 28, 11),

	/** Result cards on the search pages. */
	Compact(52, 13, 19, 17, 17, 22, 9),

	/** Inside panels. */
	Small(46, 12, 18, 15, 15, 20, 9),
}

/**
 * The one action a page is about. A disabled button cannot be focused: leave its [key] out of the group by passing null in its
 * place.
 */
@Composable
fun PrimaryButton(
	text: String,
	group: FocusGroup,
	key: String,
	modifier: Modifier = Modifier,
	icon: CrackflixIcon? = null,
	isIconFilled: Boolean = false,
	enabled: Boolean = true,
	size: ButtonSize = ButtonSize.Regular,
	onPress: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val shape = RoundedCornerShape(size.radius.px)
	val tint = if (enabled) colors.onSolid else colors.ink(.22f)
	Row(
		modifier
			.height(size.height.px)
			.control(group, key, enabled, onPress)
			.focusHalo(rememberFocusTransition(focused && enabled), shape, size.radius.px)
			.then(
				if (enabled) Modifier.dropShadow(shape, cssShadow(y = 18, blur = 44, color = colors.shadow.copy(alpha = .4f)))
				else Modifier,
			)
			.background(if (enabled) colors.solid else colors.lift(.06f), shape)
			// An icon makes the start look emptier, so the text side gets more room.
			.then(
				if (icon == null) Modifier.padding(horizontal = size.padding.px)
				else Modifier.padding(start = (size.padding - 2).px, end = (size.padding + 4).px),
			),
		horizontalArrangement = Arrangement.spacedBy(size.gap.px, Alignment.CenterHorizontally),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (icon != null) Icon(icon, size.icon.px, tint = tint, strokeWidth = 2.4f, filled = isIconFilled)
		Text(text, CrackflixType.Button.copy(fontSize = size.primaryText.textPx), color = tint)
	}
}

/**
 * A supporting action.
 *
 * @param active tints the button to show that its state is on, such as a title marked as watched.
 */
@Composable
fun SecondaryButton(
	text: String,
	group: FocusGroup,
	key: String,
	modifier: Modifier = Modifier,
	icon: CrackflixIcon? = null,
	active: ChipTone? = null,
	enabled: Boolean = true,
	size: ButtonSize = ButtonSize.Regular,
	onPress: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val tint = when {
		!enabled -> colors.ink(.22f)
		active != null -> colors.chip(active).text
		else -> colors.ink()
	}
	Row(
		modifier
			.height((size.height + 2).px)
			.controlSurface(group, key, enabled, active, size.radius, onPress)
			.padding(horizontal = (if (size == ButtonSize.Compact) 21 else 23).px),
		horizontalArrangement = Arrangement.spacedBy(9.px, Alignment.CenterHorizontally),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (icon != null) Icon(icon, (size.icon - 1).px, tint = tint, filled = active == ChipTone.Pink)
		Text(text, CrackflixType.SecondaryButton.copy(fontSize = size.secondaryText.textPx), color = tint)
	}
}

/** A square button with only an icon. [description] is what TalkBack says for it, [size] excludes the hairline. */
@Composable
fun IconButton(
	icon: CrackflixIcon,
	description: String,
	group: FocusGroup,
	key: String,
	modifier: Modifier = Modifier,
	active: ChipTone? = null,
	enabled: Boolean = true,
	size: Int = 60,
	radius: Int = 15,
	iconSize: Int = 21,
	onPress: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	Box(
		modifier
			.size((size + 2).px)
			.controlSurface(group, key, enabled, active, radius, onPress)
			.semantics { contentDescription = description },
		contentAlignment = Alignment.Center,
	) {
		Icon(
			icon,
			iconSize.px,
			tint = when {
				!enabled -> colors.ink(.22f)
				active != null -> colors.chip(active).text
				else -> colors.ink()
			},
			filled = active == ChipTone.Pink,
		)
	}
}

/** The fill, hairline, ring and behaviour shared by all dark controls. */
@Composable
internal fun Modifier.controlSurface(
	group: FocusGroup,
	key: String,
	enabled: Boolean,
	active: ChipTone?,
	radius: Int,
	onPress: () -> Unit,
): Modifier {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val shape = RoundedCornerShape(radius.px)
	val tint = active?.let(colors::chip)
	val fill: Color = when {
		!enabled -> colors.lift(.04f)
		tint != null -> tint.fill
		else -> colors.lift(if (focused) .16f else .1f)
	}
	return this
		.control(group, key, enabled, onPress)
		.focusRing(rememberFocusTransition(focused && enabled), shape, radius.px)
		.background(fill, shape)
		.border(1.px, tint?.border ?: colors.lift(if (enabled) .11f else .05f), shape)
}

/** Focus and select handling of a control. A disabled control is skipped entirely. */
@Composable
internal fun Modifier.control(group: FocusGroup, key: String, enabled: Boolean, onPress: () -> Unit): Modifier =
	if (enabled) focusItem(group, key).pressable(onPress = onPress) else semantics { disabled() }
