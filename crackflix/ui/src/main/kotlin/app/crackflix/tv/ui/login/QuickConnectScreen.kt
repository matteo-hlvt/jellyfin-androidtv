package app.crackflix.tv.ui.login

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.move
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.px

/** Everything the Quick Connect page shows. */
@Immutable
data class QuickConnectState(
	val frame: LoginFrame,
	val server: ServerBadge,
	val code: QuickConnectCode = QuickConnectCode.Loading,
	/** Web address for the QR code, encoded exactly as it is. Null when none is configured, which leaves only the code to type. */
	val qrUrl: String? = null,
	/** Whether there are profiles on this TV to go back to. */
	val hasProfiles: Boolean = false,
	/** Whether to offer a password, for servers without Quick Connect. */
	val offersPassword: Boolean = false,
	/** The open password dialog. */
	val passwordSignIn: PasswordSignIn? = null,
)

class QuickConnectActions(
	val onChangeServer: () -> Unit = {},
	/** Asks for a new code after a failure. */
	val onRetry: () -> Unit = {},
	val onShowProfiles: () -> Unit = {},
	/** Opens the password dialog, by setting [QuickConnectState.passwordSignIn]. */
	val onUsePassword: () -> Unit = {},
	val onSignIn: (userName: String, password: String) -> Unit = { _, _ -> },
	/** Closes the password dialog and stops a running attempt. */
	val onCancelSignIn: () -> Unit = {},
)

/** Signs this TV in with a code that is entered or scanned on another device. BACK is left to the app. */
@Composable
fun QuickConnectScreen(state: QuickConnectState, actions: QuickConnectActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus(CodeKey)
	LoginPage(state.frame, focus, modifier) {
		ServerStrip(state.server, actions.onChangeServer) { focus.focus(CodeKey) }

		val card = rememberFocusGroup(CodeKey, listOf(CodeKey))
		QuickConnectCard(
			code = state.code,
			qrUrl = state.qrUrl,
			group = card,
			modifier = Modifier
				.align(Alignment.TopCenter)
				.padding(top = 308.px)
				.focusGroup(card, FocusLayout.Column) { move ->
					when (move) {
						Move.Up -> focus.focus(ServerStripGroup)
						Move.Down -> focus.focus("options")
						else -> false
					}
				},
			usePassword = actions.onUsePassword.takeIf { state.offersPassword },
			onRetry = actions.onRetry,
		)

		val options = rememberFocusGroup(
			id = "options",
			keys = listOfNotNull("profiles".takeIf { state.hasProfiles }, "password".takeIf { state.offersPassword }),
		)
		Row(
			Modifier
				.align(Alignment.TopCenter)
				.padding(top = 790.px)
				.focusGroup(options, FocusLayout.Row) { it == Move.Up && focus.focus(CodeKey) },
			horizontalArrangement = Arrangement.spacedBy(18.px),
		) {
			if (state.hasProfiles) {
				GlassButton(
					stringResource(R.string.crackflix_login_existing_profile),
					CrackflixIcons.Users,
					options,
					"profiles",
					actions.onShowProfiles,
				)
			}
			if (state.offersPassword) {
				GlassButton(stringResource(R.string.crackflix_login_with_password), CrackflixIcons.KeyRound, options, "password", actions.onUsePassword)
			}
		}
	}
	if (state.passwordSignIn != null) PasswordDialog(state.passwordSignIn, actions.onSignIn, actions.onCancelSignIn)
}
