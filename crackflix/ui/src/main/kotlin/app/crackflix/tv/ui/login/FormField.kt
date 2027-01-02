package app.crackflix.tv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicSecureTextField
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.KeyboardActionHandler
import androidx.compose.foundation.text.input.TextFieldDecorator
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType as autofillType
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.FocusTransition
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.isSelect
import app.crackflix.tv.ui.focus.move
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** What a [FormField] is for. It decides about the keyboard, about hiding the text and about what a password manager offers. */
internal enum class FieldKind { Address, UserName, Password }

/**
 * A text field for the remote. Focus alone does not open the keyboard, because it would cover the page on the way past: select
 * does. Up and Down leave the field, Left and Right move the cursor. A connected keyboard can type right away.
 *
 * @param isLast the field is the last one: the keyboard's action key calls [onDone]. Otherwise it moves on to the next field.
 * @param editing the key of the field in [group] the keyboard is open for, shared between all fields of the form.
 */
@Composable
internal fun FormField(
	state: TextFieldState,
	label: String,
	kind: FieldKind,
	group: FocusGroup,
	key: String,
	editing: MutableState<String?>,
	onExit: (Move) -> Boolean,
	modifier: Modifier = Modifier,
	placeholder: String? = null,
	isRevealed: Boolean = false,
	hasFailed: Boolean = false,
	isLast: Boolean = true,
	onDone: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val keyboard = LocalSoftwareKeyboardController.current
	val isEditing = editing.value == key
	LaunchedEffect(focused, isEditing) {
		if (focused && isEditing) keyboard?.show()
	}

	val options = KeyboardOptions(
		capitalization = KeyboardCapitalization.None,
		autoCorrectEnabled = false,
		keyboardType = when (kind) {
			FieldKind.Address -> KeyboardType.Uri
			FieldKind.UserName -> KeyboardType.Text
			FieldKind.Password -> KeyboardType.Password
		},
		imeAction = if (isLast) ImeAction.Go else ImeAction.Next,
		showKeyboardOnFocus = isEditing,
	)
	val onAction = KeyboardActionHandler {
		if (isLast) {
			editing.value = null
			keyboard?.hide()
			onDone()
		} else {
			group.move(Move.Down, FocusLayout.Column, isRtl = false)
			editing.value = group.focusedKey
		}
	}
	val fieldModifier = Modifier
		.fillMaxWidth()
		.onPreviewKeyEvent { event ->
			val move = event.move
			when {
				// Enter on a connected keyboard sends the form, once the field is being edited.
				event.isSelect && !(isEditing && event.key != Key.DirectionCenter) -> {
					if (event.isDown) {
						editing.value = key
						keyboard?.show()
					}
					true
				}
				move == Move.Up || move == Move.Down -> {
					if (event.isDown) {
						editing.value = null
						if (!group.move(move, FocusLayout.Column, isRtl = false)) onExit(move)
					}
					true
				}
				move != null -> {
					if (event.isDown) state.moveCursor(if (move == Move.Left) -1 else 1)
					true
				}
				else -> false
			}
		}
		.focusItem(group, key)
		.semantics {
			contentDescription = label
			when (kind) {
				FieldKind.Address -> Unit
				FieldKind.UserName -> autofillType = ContentType.Username
				FieldKind.Password -> autofillType = ContentType.Password
			}
		}
	val style = rubik(400, 20, 1.2).copy(color = colors.ink())
	val cursor = SolidColor(CrackflixPalette.Cyan)
	val decorator = TextFieldDecorator { text ->
		FieldBox(rememberFocusTransition(focused), hasFailed) {
			if (state.text.isEmpty() && placeholder != null) Text(placeholder, rubik(400, 20, 1.2), color = colors.ink(.34f))
			text()
		}
	}

	Column(modifier, verticalArrangement = Arrangement.spacedBy(10.px)) {
		Text(label, rubik(500, 15), Modifier.clearAndSetSemantics {}, color = colors.ink(.62f))
		if (kind == FieldKind.Password) {
			BasicSecureTextField(
				state = state,
				modifier = fieldModifier,
				textStyle = style,
				keyboardOptions = options,
				onKeyboardAction = onAction,
				cursorBrush = cursor,
				decorator = decorator,
				textObfuscationMode = if (isRevealed) TextObfuscationMode.Visible else TextObfuscationMode.RevealLastTyped,
			)
		} else {
			BasicTextField(
				state = state,
				modifier = fieldModifier,
				textStyle = style,
				keyboardOptions = options,
				onKeyboardAction = onAction,
				lineLimits = TextFieldLineLimits.SingleLine,
				cursorBrush = cursor,
				decorator = decorator,
			)
		}
	}
}

/** Moves the cursor by hand: on some remotes a text field would use Left and Right to look for another control. */
private fun TextFieldState.moveCursor(step: Int) = edit {
	val text = asCharSequence()
	val cursor = selection.end
	if (cursor + step in 0..length) placeCursorBeforeCharAt(Character.offsetByCodePoints(text, cursor, step))
}

@Composable
private fun FieldBox(transition: FocusTransition, hasFailed: Boolean, content: @Composable BoxScope.() -> Unit) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(13.px)
	Box(
		Modifier
			.fillMaxWidth()
			.height(62.px)
			.focusRing(transition, shape, 13.px)
			.background(colors.lift(.07f), shape)
			.border(1.px, if (hasFailed) colors.chipRed.border else colors.lift(.14f), shape)
			.padding(horizontal = 20.px),
		contentAlignment = Alignment.CenterStart,
		content = content,
	)
}

/** One line below the fields of a form: what it is doing, or why it failed. The line keeps its place while it is empty. */
@Composable
internal fun FormMessage(status: FormStatus, checking: String, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	Row(
		modifier.fillMaxWidth().heightIn(min = 48.px).semantics { liveRegion = LiveRegionMode.Polite },
		horizontalArrangement = Arrangement.spacedBy(12.px),
	) {
		val (icon, text, tint) = when (status) {
			FormStatus.Idle -> return@Row
			FormStatus.Checking -> Triple(CrackflixIcons.Hourglass, checking, colors.ink(.62f))
			is FormStatus.Failed -> Triple(CrackflixIcons.CircleAlert, status.reason, colors.chipRed.text)
		}
		Icon(icon, 20.px, Modifier.padding(top = 2.px), tint = tint)
		Text(text, rubik(400, 16, 1.5), Modifier.weight(1f), color = tint, maxLines = 2)
	}
}
