package app.crackflix.tv.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionList
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** What select on [row] opens: its options, or the question before its action. */
@Composable
internal fun RowDialog(row: SettingsRow, actions: SettingsActions, onDismiss: () -> Unit) {
	when (row) {
		is ChoiceRow -> ChoiceDialog(row, onDismiss) { option ->
			onDismiss()
			if (option != row.selected) actions.onChoose(row.id, option)
		}

		is ActionRow -> row.confirmation?.let { ConfirmDialog(row.id, it, actions, onDismiss) }
		is UsageRow -> row.confirmation?.let { ConfirmDialog(row.id, it, actions, onDismiss) }
		is ToggleRow, is SliderRow -> Unit
	}
}

/** The options of [row]. It starts on the current one, which can be far down a long list. */
@Composable
private fun ChoiceDialog(row: ChoiceRow, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
	Dialog(row.title, onDismiss, width = 620) {
		Text(row.title, rubik(600, 30, 1.1, -.014), Modifier.padding(bottom = 22.px).semantics { heading() }, maxLines = 2)
		val group = rememberFocusGroup("list", row.options.map { it.id }, initialKey = row.selected)
		OptionList(row.options.map { Option(it.id, it.label, it.detail) }, group, setOfNotNull(row.selected), onSelect = onSelect)
	}
}

@Composable
private fun ConfirmDialog(id: String, confirmation: SettingsConfirmation, actions: SettingsActions, onDismiss: () -> Unit) {
	Dialog(confirmation.title, onDismiss, width = 680, entry = "buttons") {
		Text(confirmation.title, rubik(600, 30, 1.15, -.014), Modifier.semantics { heading() }, maxLines = 2)
		Text(
			confirmation.message,
			rubik(400, 18, 1.55),
			Modifier.padding(top = 14.px, bottom = 10.px),
			color = CrackflixTheme.colors.ink(.66f),
			maxLines = 6,
		)
		// Focus starts on the way out.
		val group = rememberFocusGroup("buttons", listOf("cancel", "confirm"))
		DialogFooter(group) {
			SecondaryButton(stringResource(R.string.crackflix_settings_cancel), group, "cancel", onPress = onDismiss)
			SecondaryButton(confirmation.confirm, group, "confirm", active = ChipTone.Red) {
				onDismiss()
				actions.onAction(id)
			}
		}
	}
}
