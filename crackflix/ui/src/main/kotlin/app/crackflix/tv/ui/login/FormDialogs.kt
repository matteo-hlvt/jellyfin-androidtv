package app.crackflix.tv.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.ListRow
import app.crackflix.tv.ui.component.ListRowSize
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.aboveKeyboard
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Asks for the address of a server. */
@Composable
internal fun AddressDialog(status: FormStatus, onConnect: (String) -> Unit, onDismiss: () -> Unit) {
	val address = rememberTextFieldState()
	Form(
		title = stringResource(R.string.crackflix_login_address_title),
		body = stringResource(R.string.crackflix_login_address_body),
		status = status,
		checking = stringResource(R.string.crackflix_login_address_checking),
		submitLabel = stringResource(R.string.crackflix_login_connect),
		canSubmit = address.text.isNotBlank(),
		keys = listOf("address"),
		failedKey = "address",
		onSubmit = { onConnect(address.text.toString().trim()) },
		onDismiss = onDismiss,
	) { form ->
		FormField(
			state = address,
			label = stringResource(R.string.crackflix_login_address_label),
			kind = FieldKind.Address,
			group = form.fields,
			key = "address",
			editing = form.editing,
			onExit = form.onExit,
			placeholder = stringResource(R.string.crackflix_login_address_example),
			hasFailed = status is FormStatus.Failed,
			onDone = form.submit,
		)
	}
}

/** Signs in with a password, as a new account or to renew the sign-in of a profile on this TV. */
@Composable
internal fun PasswordDialog(signIn: PasswordSignIn, onSignIn: (userName: String, password: String) -> Unit, onDismiss: () -> Unit) {
	val userName = rememberTextFieldState(signIn.userName.orEmpty())
	// Not saved: a password must not end up in the saved state of the app.
	val password = remember { TextFieldState() }
	var isRevealed by remember { mutableStateOf(false) }
	val asksUser = signIn.userName == null
	Form(
		title = stringResource(if (asksUser) R.string.crackflix_login_password_title else R.string.crackflix_login_password_title_again),
		body = signIn.userName?.let { stringResource(R.string.crackflix_login_password_body_again, it) },
		status = signIn.status,
		checking = stringResource(R.string.crackflix_login_password_checking),
		submitLabel = stringResource(R.string.crackflix_login_sign_in),
		// Accounts without a password exist, so an empty one can be sent.
		canSubmit = userName.text.isNotBlank(),
		keys = listOfNotNull("user".takeIf { asksUser }, "password", "reveal"),
		failedKey = "password",
		onSubmit = { onSignIn(userName.text.toString().trim(), password.text.toString()) },
		onDismiss = onDismiss,
	) { form ->
		if (asksUser) {
			FormField(
				state = userName,
				label = stringResource(R.string.crackflix_login_user_label),
				kind = FieldKind.UserName,
				group = form.fields,
				key = "user",
				editing = form.editing,
				onExit = form.onExit,
				isLast = false,
				onDone = form.submit,
			)
		}
		FormField(
			state = password,
			label = stringResource(R.string.crackflix_login_password_label),
			kind = FieldKind.Password,
			group = form.fields,
			key = "password",
			editing = form.editing,
			onExit = form.onExit,
			isRevealed = isRevealed,
			hasFailed = signIn.status is FormStatus.Failed,
			onDone = form.submit,
		)
		ListRow(
			label = stringResource(R.string.crackflix_login_password_show),
			group = form.fields,
			key = "reveal",
			size = ListRowSize.Compact,
			icon = if (isRevealed) CrackflixIcons.Eye else CrackflixIcons.EyeOff,
			toggled = isRevealed,
		) { isRevealed = !isRevealed }
	}
}

/** What the fields of a [Form] need from it. */
private class FormScope(
	val fields: FocusGroup,
	val editing: MutableState<String?>,
	val onExit: (Move) -> Boolean,
	val submit: () -> Unit,
)

/**
 * A dialog with text fields, a line about the attempt, and the buttons.
 *
 * @param failedKey the field to return to when the attempt failed, since the answer is most likely there.
 */
@Composable
private fun Form(
	title: String,
	body: String?,
	status: FormStatus,
	checking: String,
	submitLabel: String,
	canSubmit: Boolean,
	keys: List<String>,
	failedKey: String,
	onSubmit: () -> Unit,
	onDismiss: () -> Unit,
	fields: @Composable (FormScope) -> Unit,
) {
	val editing = remember { mutableStateOf<String?>(null) }
	Dialog(title, onDismiss, Modifier.aboveKeyboard(isTyping = editing.value != null), width = 660, entry = "fields") { focus ->
		val group = rememberFocusGroup("fields", keys)
		val isReady = canSubmit && status != FormStatus.Checking
		val onExit = { move: Move -> move == Move.Down && focus.focus("footer") }
		LaunchedEffect(status) {
			if (status is FormStatus.Failed) group.focus(failedKey)
		}

		Text(title, rubik(600, 30, 1.1, -.014), Modifier.semantics { heading() })
		if (body != null) {
			Text(body, rubik(400, 16, 1.5), Modifier.padding(top = 12.px), color = CrackflixTheme.colors.ink(.6f), maxLines = 3)
		}
		Column(
			Modifier.padding(top = 24.px, bottom = 16.px).focusGroup(group, FocusLayout.Column, onExit),
			verticalArrangement = Arrangement.spacedBy(18.px),
		) {
			fields(FormScope(group, editing, onExit) { if (isReady) onSubmit() })
		}
		FormMessage(status, checking)

		val buttons = rememberFocusGroup("footer", listOf("cancel", "submit".takeIf { isReady }), homeKey = "submit".takeIf { isReady })
		DialogFooter(buttons, onExit = { it == Move.Up && focus.focus("fields") }) {
			SecondaryButton(stringResource(R.string.crackflix_login_cancel), buttons, "cancel", onPress = onDismiss)
			PrimaryButton(submitLabel, buttons, "submit", enabled = isReady, onPress = onSubmit)
		}
	}
}

/** Asks before something is removed from this TV. It starts on Cancel, so a second press by accident removes nothing. */
@Composable
internal fun RemoveDialog(title: String, body: String, onRemove: () -> Unit, onDismiss: () -> Unit) {
	Dialog(title, onDismiss, width = 620, entry = "footer") {
		Text(title, rubik(600, 28, 1.2, -.014), Modifier.semantics { heading() }, maxLines = 3)
		Text(body, rubik(400, 17, 1.5), Modifier.padding(top = 14.px, bottom = 10.px), color = CrackflixTheme.colors.ink(.62f), maxLines = 4)
		val buttons = rememberFocusGroup("footer", listOf("cancel", "remove"))
		DialogFooter(buttons) {
			SecondaryButton(stringResource(R.string.crackflix_login_cancel), buttons, "cancel", onPress = onDismiss)
			SecondaryButton(
				stringResource(R.string.crackflix_login_remove),
				buttons,
				"remove",
				icon = CrackflixIcons.Trash2,
				active = ChipTone.Red,
			) {
				onDismiss()
				onRemove()
			}
		}
	}
}
