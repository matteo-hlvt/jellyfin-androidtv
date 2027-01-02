package app.crackflix.tv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.aboveKeyboard
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.move
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Asks for the name of a new playlist. The keyboard of the television opens by itself, and its action key creates the playlist. */
@Composable
internal fun PlaylistNameDialog(title: String, onCreate: (String) -> Unit, onDismiss: () -> Unit) {
	val createLabel = stringResource(R.string.crackflix_detail_playlist_create)
	val heading = stringResource(R.string.crackflix_detail_playlist_new)
	var name by rememberSaveable(stateSaver = TextFieldValue.Saver) { mutableStateOf(TextFieldValue()) }
	val canCreate = name.text.isNotBlank()
	val create = { if (canCreate) onCreate(name.text.trim()) }
	// The keyboard is open for as long as the field has focus.
	var isTyping by remember { mutableStateOf(true) }
	Dialog(heading, onDismiss, Modifier.aboveKeyboard(isTyping), width = 680, entry = "name") { focus ->
		Kicker(title, Modifier.padding(bottom = 12.px))
		Text(heading, rubik(600, 30, 1.1, -.014), Modifier.padding(bottom = 22.px).semantics { heading() })
		val field = rememberFocusGroup("name", listOf("field"))
		val isInField by field.isFocused("field")
		LaunchedEffect(isInField) { isTyping = isInField }
		NameField(name, field, { name = it }, onDone = create, onDown = { focus.focus("buttons") })
		val buttons = rememberFocusGroup("buttons", listOf("cancel", "create".takeIf { canCreate }), homeKey = "create")
		DialogFooter(buttons, Modifier.padding(top = 8.px), onExit = { it == Move.Up && focus.focus("name") }) {
			SecondaryButton(stringResource(R.string.crackflix_detail_cancel), buttons, "cancel", onPress = onDismiss)
			PrimaryButton(createLabel, buttons, "create", enabled = canCreate, onPress = create)
		}
	}
}

@Composable
private fun NameField(
	value: TextFieldValue,
	group: FocusGroup,
	onChange: (TextFieldValue) -> Unit,
	onDone: () -> Unit,
	onDown: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val label = stringResource(R.string.crackflix_detail_playlist_name)
	val focused by group.isFocused("field")
	val shape = RoundedCornerShape(15.px)
	BasicTextField(
		value = value,
		onValueChange = { onChange(it) },
		modifier = Modifier
			.fillMaxWidth()
			.focusGroup(group, FocusLayout.Row)
			// A text field moves system focus on its own when it gets a direction press, past everything this dialog manages.
			.onPreviewKeyEvent { event ->
				val move = event.move ?: return@onPreviewKeyEvent false
				if (event.isDown) {
					when (move) {
						Move.Down -> onDown()
						Move.Left -> onChange(value.moveCursor(-1))
						Move.Right -> onChange(value.moveCursor(1))
						Move.Up -> Unit
					}
				}
				true
			}
			.focusItem(group, "field")
			.semantics { contentDescription = label },
		singleLine = true,
		textStyle = rubik(500, 20).copy(color = colors.ink()),
		cursorBrush = SolidColor(CrackflixPalette.Cyan),
		keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
		keyboardActions = KeyboardActions(onDone = { onDone() }),
		decorationBox = { input ->
			Box(
				Modifier
					.fillMaxWidth()
					.height(64.px)
					.focusRing(rememberFocusTransition(focused), shape, 15.px)
					.background(colors.lift(.07f), shape)
					.border(1.px, colors.lift(.11f), shape)
					.padding(horizontal = 22.px),
				contentAlignment = Alignment.CenterStart,
			) {
				if (value.text.isEmpty()) Text(label, rubik(400, 20), color = colors.ink(.4f))
				input()
			}
		},
	)
}

private fun TextFieldValue.moveCursor(step: Int): TextFieldValue =
	copy(selection = TextRange((selection.end + step).coerceIn(0, text.length)))
