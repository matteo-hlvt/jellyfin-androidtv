package app.crackflix.tv.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything the server page shows. */
@Immutable
data class ServerState(
	val frame: LoginFrame,
	val saved: List<ServerEntry> = emptyList(),
	/** Servers found on the network that are not saved yet. The list may grow while the page is open; append to it. */
	val found: List<ServerEntry> = emptyList(),
	val isSearching: Boolean = false,
	/** The TV has no network connection, so there is nothing to search. */
	val isOffline: Boolean = false,
	/** The server that was picked and is being contacted. */
	val connectingId: String? = null,
	/** Progress of the address the user entered. The dialog stays open until the app leaves the page. */
	val addressStatus: FormStatus = FormStatus.Idle,
)

class ServerActions(
	val onSelect: (ServerEntry) -> Unit = {},
	/** Removes a saved server from this TV. The user has confirmed it. */
	val onRemove: (ServerEntry) -> Unit = {},
	val onSearchAgain: () -> Unit = {},
	/** Connects to an address as the user typed it: with or without scheme, port and path. */
	val onConnect: (address: String) -> Unit = {},
	/** The address dialog was closed. Stop a running attempt and reset [ServerState.addressStatus]. */
	val onCancelConnect: () -> Unit = {},
	/** Handles BACK. Null leaves it to the app's navigation. */
	val onBack: (() -> Unit)? = null,
)

/** Picks the server to sign in to: a saved one, one on the network or any address. */
@Composable
fun ServerScreen(state: ServerState, actions: ServerActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus(ServerListGroup, ServerButtonsGroup)
	var isEntering by rememberSaveable { mutableStateOf(false) }
	var removing by rememberSaveable { mutableStateOf<String?>(null) }
	BackHandler(enabled = actions.onBack != null) { actions.onBack?.invoke() }

	val servers = state.saved + state.found
	val list = rememberFocusGroup(
		id = ServerListGroup,
		keys = servers.map { it.id },
		initialKey = state.saved.find { it.isCurrent }?.id,
		owner = focus,
	)
	LoginPage(
		state.frame,
		focus,
		modifier,
		onKey = { event ->
			val server = state.saved.find { it.id == list.focusedKey }
			(event.key == Key.Menu && event.isDown && server != null).also { if (it) removing = server?.id }
		},
	) {
		Column(
			Modifier
				.align(Alignment.TopCenter)
				.padding(top = 204.px)
				.size(840.px, 750.px)
				.loginCard(26)
				.padding(horizontal = 45.px, vertical = 41.px),
		) {
			CardChip(stringResource(R.string.crackflix_login_servers_kicker), CrackflixIcons.Server)
			Text(
				stringResource(if (state.saved.isEmpty()) R.string.crackflix_login_servers_title_first else R.string.crackflix_login_servers_title),
				rubik(600, 34, 1.1, -.02),
				Modifier.padding(top = 20.px, bottom = 12.px).semantics { heading() },
			)
			Text(stringResource(R.string.crackflix_login_servers_body), rubik(400, 16, 1.5), color = CrackflixTheme.colors.ink(.62f))
			ServerList(
				state = state,
				group = list,
				modifier = Modifier.padding(top = 20.px).weight(1f),
				onExit = { it == Move.Down && focus.focus(ServerButtonsGroup) },
				onRemove = { removing = it.id },
				onSelect = actions.onSelect,
			)
			val buttons = rememberFocusGroup(ServerButtonsGroup, listOf("enter", "search".takeIf { !state.isSearching }))
			Row(
				Modifier
					.fillMaxWidth()
					.padding(top = 20.px)
					.focusGroup(buttons, FocusLayout.Row) { it == Move.Up && focus.focus(ServerListGroup) },
				horizontalArrangement = Arrangement.spacedBy(14.px),
			) {
				SecondaryButton(stringResource(R.string.crackflix_login_servers_enter), buttons, "enter", icon = CrackflixIcons.Keyboard) {
					isEntering = true
				}
				SecondaryButton(
					stringResource(R.string.crackflix_login_servers_search),
					buttons,
					"search",
					icon = CrackflixIcons.RefreshCw,
					enabled = !state.isSearching,
					onPress = actions.onSearchAgain,
				)
			}
		}
		if (state.saved.isNotEmpty()) {
			Text(
				stringResource(R.string.crackflix_login_servers_hold).uppercase(),
				mono(400, 14, 1, .06).copy(shadow = textShadow(y = 2, blur = 12)),
				Modifier.align(Alignment.BottomCenter).padding(bottom = 64.px),
				color = CrackflixTheme.colors.ink(.5f),
			)
		}
	}

	if (isEntering) {
		AddressDialog(state.addressStatus, actions.onConnect) {
			isEntering = false
			actions.onCancelConnect()
		}
	}
	state.saved.find { it.id == removing }?.let { server ->
		RemoveDialog(
			title = stringResource(R.string.crackflix_login_server_remove_title, server.name),
			body = stringResource(R.string.crackflix_login_server_remove_body),
			onRemove = { actions.onRemove(server) },
			onDismiss = { removing = null },
		)
	}
}

internal const val ServerListGroup = "servers"
internal const val ServerButtonsGroup = "actions"
