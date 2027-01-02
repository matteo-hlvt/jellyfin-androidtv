package app.crackflix.tv.login

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.ui.login.FormStatus
import app.crackflix.tv.ui.login.LoginFrame
import app.crackflix.tv.ui.login.PasswordSignIn
import app.crackflix.tv.ui.login.ProfilesActions
import app.crackflix.tv.ui.login.ProfilesScreen
import app.crackflix.tv.ui.login.ProfilesState
import app.crackflix.tv.ui.login.QuickConnectActions
import app.crackflix.tv.ui.login.QuickConnectCode
import app.crackflix.tv.ui.login.QuickConnectScreen
import app.crackflix.tv.ui.login.ServerActions
import app.crackflix.tv.ui.login.ServerBadge
import app.crackflix.tv.ui.login.ServerScreen
import app.crackflix.tv.ui.login.ServerState
import app.crackflix.tv.ui.login.rememberTypedByline
import app.crackflix.tv.ui.shell.LocalMessageHost
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.model.ApiClientErrorLoginState
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.ConnectedQuickConnectState
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.PendingQuickConnectState
import org.jellyfin.androidtv.auth.model.QuickConnectState
import org.jellyfin.androidtv.auth.model.ServerUnavailableState
import org.jellyfin.androidtv.auth.model.UnavailableQuickConnectState
import org.jellyfin.androidtv.auth.model.UnknownQuickConnectState
import org.jellyfin.androidtv.auth.model.UnreachableQuickConnectState
import org.jellyfin.androidtv.ui.startup.UserLoginViewModel
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import java.net.URI
import kotlin.time.toJavaDuration
import app.crackflix.tv.ui.login.QuickConnectState as QuickConnectPageState

/**
 * The pages before anyone is signed in. All of them share one Quick Connect attempt: it starts when they appear, survives moving
 * between them and between the number and the QR code, and ends when they disappear or when another server is picked.
 */
@Composable
fun SignInRoute(viewModel: SignInViewModel, login: UserLoginViewModel, deployment: Deployment, intro: Intro) {
	val state by viewModel.state.collectAsStateWithLifecycle()
	val quickConnect by login.quickConnectState.collectAsStateWithLifecycle()
	val loginState by login.loginState.collectAsStateWithLifecycle()

	val messages = LocalMessageHost.current
	LaunchedEffect(viewModel, messages) { viewModel.messages.collect { messages.show(it, isFailure = true) } }

	val lifecycle = LocalLifecycleOwner.current.lifecycle
	LaunchedEffect(viewModel, lifecycle) { lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { viewModel.watchServer() } }

	val canSignIn = state.server != null && state.problem == null
	LifecycleStartEffect(state.server?.id, state.server?.address, canSignIn) {
		login.setServer(state.server?.id)
		if (canSignIn) login.initiateQuickconnect()
		onStopOrDispose { login.stopQuickConnect() }
	}

	val frame = LoginFrame(
		footer = listOf(stringResource(R.string.app_name_release), BuildConfig.VERSION_NAME),
		splash = state.server?.splash,
		byline = rememberTypedByline(deployment.byline, intro::awaitEnd),
	)
	val address = state.server?.address ?: state.expectedAddress
	val server = ServerBadge(
		name = state.server?.name ?: address?.let(::hostOf).orEmpty(),
		host = address?.let(::hostOf)?.takeIf { it != state.server?.name && state.server != null },
		status = state.serverStatus,
	)
	val code = codeOf(state, quickConnect, loginState)
	val password = state.password?.let { PasswordSignIn(it.userName, passwordStatusOf(loginState, state.server?.name.orEmpty())) }
	val onSignIn = { userName: String, secret: String -> login.login(userName, secret) }
	val onCancelSignIn = {
		login.cancelLogin()
		viewModel.closePassword()
	}

	val onBack = remember(state.page, state.server) { viewModel.backAction(state.page) }
	BackHandler(enabled = onBack != null) { onBack?.invoke() }

	val memory = rememberSaveableStateHolder()
	when (state.page) {
		SignInPage.QuickConnect -> QuickConnectScreen(
			state = QuickConnectPageState(
				frame = frame,
				server = server,
				code = code,
				qrUrl = deployment.signInUrl,
				hasProfiles = state.profiles.isNotEmpty(),
				offersPassword = quickConnect == UnavailableQuickConnectState,
				passwordSignIn = password,
			),
			actions = remember(viewModel, login) {
				QuickConnectActions(
					onChangeServer = viewModel::openServers,
					onRetry = {
						if (viewModel.state.value.server == null) viewModel.findExpectedServer() else {
							login.clearLoginState()
							login.initiateQuickconnect()
						}
					},
					onShowProfiles = viewModel::openProfiles,
					onUsePassword = { viewModel.askPassword() },
					onSignIn = onSignIn,
					onCancelSignIn = onCancelSignIn,
				)
			},
		)

		// Coming back from the code continues where the user was, as long as these are the profiles of the same server
		SignInPage.Profiles -> memory.SaveableStateProvider("profiles-${state.server?.id}") {
			ProfilesScreen(
				state = ProfilesState(frame, server, state.profiles, state.openingId, code, passwordSignIn = password),
				actions = remember(viewModel, login) {
					ProfilesActions(
						onChangeServer = viewModel::openServers,
						onSelect = viewModel::open,
						onRemove = viewModel::remove,
						onAddAccount = viewModel::openQuickConnect,
						onSignIn = onSignIn,
						onCancelSignIn = onCancelSignIn,
					)
				},
			)
		}

		SignInPage.Servers -> ServerScreen(
			state = ServerState(
				frame = frame,
				saved = state.savedServers.map { if (it.isCurrent) it.copy(status = state.serverStatus) else it },
				found = state.foundServers,
				isSearching = state.isSearching,
				isOffline = state.isOffline,
				connectingId = state.connectingId,
				addressStatus = state.addressStatus,
			),
			actions = remember(viewModel) {
				ServerActions(
					onSelect = viewModel::open,
					onRemove = viewModel::remove,
					onSearchAgain = viewModel::search,
					onConnect = viewModel::connect,
					onCancelConnect = viewModel::cancelConnect,
				)
			},
		)
	}
}

/** What the card with the code shows. While the password dialog is open, [login] belongs to that. */
@Composable
private fun codeOf(state: SignInState, quickConnect: QuickConnectState, login: LoginState?): QuickConnectCode {
	val problem = state.problem
	val unreachable = QuickConnectCode.Failed(stringResource(R.string.crackflix_sign_in_unreachable, state.server?.name.orEmpty()))
	return when {
		problem != null -> QuickConnectCode.Failed(problem)
		login != null && state.password == null -> when (login) {
			AuthenticatingState, AuthenticatedState -> QuickConnectCode.SigningIn()
			ServerUnavailableState -> unreachable
			else -> QuickConnectCode.Failed(stringResource(R.string.crackflix_sign_in_failed, state.server?.name.orEmpty()))
		}

		else -> when (quickConnect) {
			UnknownQuickConnectState -> QuickConnectCode.Loading
			UnavailableQuickConnectState -> QuickConnectCode.Unavailable
			UnreachableQuickConnectState -> unreachable
			is PendingQuickConnectState ->
				QuickConnectCode.Ready(quickConnect.code, quickConnect.expiresAt, QuickConnectRequests.Lifetime.toJavaDuration())
			ConnectedQuickConnectState -> QuickConnectCode.SigningIn()
		}
	}
}

@Composable
private fun passwordStatusOf(login: LoginState?, server: String): FormStatus = when (login) {
	null -> FormStatus.Idle
	AuthenticatingState, AuthenticatedState -> FormStatus.Checking
	ServerUnavailableState -> FormStatus.Failed(stringResource(R.string.crackflix_sign_in_unreachable, server))
	is ApiClientErrorLoginState -> FormStatus.Failed(
		if ((login.error as? InvalidStatusException)?.status == Unauthorized) stringResource(R.string.crackflix_sign_in_wrong_password)
		else stringResource(R.string.crackflix_sign_in_failed, server)
	)

	else -> FormStatus.Failed(stringResource(R.string.crackflix_sign_in_failed, server))
}

/** The part of an address people recognise: its host, with the port when that is not the usual one. */
internal fun hostOf(address: String): String {
	val uri = runCatching { URI(address) }.getOrNull()
	val host = uri?.host ?: return withoutCredentials(address)
	return if (uri.port == -1) host else "$host:${uri.port}"
}

private const val Unauthorized = 401
