package org.jellyfin.androidtv.ui.startup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.login.QuickConnectProgress
import app.crackflix.tv.login.QuickConnectRequests
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.AutomaticAuthenticateMethod
import org.jellyfin.androidtv.auth.model.ConnectedQuickConnectState
import org.jellyfin.androidtv.auth.model.CredentialAuthenticateMethod
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.PendingQuickConnectState
import org.jellyfin.androidtv.auth.model.QuickConnectAuthenticateMethod
import org.jellyfin.androidtv.auth.model.QuickConnectState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.UnavailableQuickConnectState
import org.jellyfin.androidtv.auth.model.UnknownQuickConnectState
import org.jellyfin.androidtv.auth.model.UnreachableQuickConnectState
import org.jellyfin.androidtv.auth.model.User
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.extensions.quickConnectApi
import org.jellyfin.sdk.model.DeviceInfo
import java.util.UUID

class UserLoginViewModel(
	jellyfin: Jellyfin,
	private val serverRepository: ServerRepository,
	private val authenticationRepository: AuthenticationRepository,
	private val defaultDeviceInfo: DeviceInfo,
) : ViewModel() {
	private val _loginState = MutableStateFlow<LoginState?>(null)
	val loginState = _loginState.asStateFlow()

	private var loginJob: Job? = null

	var forcedUsername: String? = null

	private val _server = MutableStateFlow<Server?>(null)
	val server = _server.asStateFlow()

	private val quickConnectApi = jellyfin.createApi()
	private var quickConnectJob: Job? = null
	private val _quickConnectState = MutableStateFlow<QuickConnectState>(UnknownQuickConnectState)
	val quickConnectState = _quickConnectState.asStateFlow()
	fun authenticate(server: Server, user: User): Flow<LoginState> =
		authenticationRepository.authenticate(server, AutomaticAuthenticateMethod(user))

	fun login(username: String, password: String) {
		val server = server.value ?: return
		loginJob?.cancel()
		_loginState.value = AuthenticatingState
		loginJob = authenticationRepository.authenticate(server, CredentialAuthenticateMethod(username, password)).onEach {
			_loginState.value = it
		}.launchIn(viewModelScope)
	}

	/**
	 * Stop signing in with a password, leaving Quick Connect as it is.
	 */
	fun cancelLogin() {
		loginJob?.cancel()
		_loginState.value = null
	}

	fun clearLoginState() {
		stopQuickConnect()
		cancelLogin()
	}

	/**
	 * Start a new Quick Connect flow. Does nothing when already active. A code that expires is replaced by a new one, until the user
	 * approves one or [stopQuickConnect] is called.
	 */
	fun initiateQuickconnect() {
		// Already initialized
		if (quickConnectState.value != UnknownQuickConnectState || quickConnectJob?.isActive == true) return

		val server = server.value ?: return
		val requests = QuickConnectRequests(
			initiate = {
				withContext(Dispatchers.IO) {
					quickConnectApi.update(
						baseUrl = server.address,
						deviceInfo = defaultDeviceInfo.forUser(UUID.randomUUID()),
					)

					quickConnectApi.quickConnectApi.initiateQuickConnect().content
				}
			},
			check = { secret ->
				withContext(Dispatchers.IO) {
					quickConnectApi.quickConnectApi.getQuickConnectState(secret = secret).content
				}
			},
		)

		quickConnectJob = requests.progress.onEach { progress ->
			_quickConnectState.value = when (progress) {
				is QuickConnectProgress.Pending -> PendingQuickConnectState(progress.code, progress.expiresAt)
				is QuickConnectProgress.Approved -> ConnectedQuickConnectState
				QuickConnectProgress.Unreachable -> UnreachableQuickConnectState
				QuickConnectProgress.Unavailable -> UnavailableQuickConnectState
			}

			if (progress is QuickConnectProgress.Approved) {
				_loginState.emitAll(authenticationRepository.authenticate(server, QuickConnectAuthenticateMethod(progress.secret)))
			}
		}.launchIn(viewModelScope)
	}

	/**
	 * Forget the current Quick Connect flow and stop communicating with the server about it.
	 */
	fun stopQuickConnect() {
		quickConnectJob?.cancel()
		quickConnectJob = null
		_quickConnectState.value = UnknownQuickConnectState
	}

	fun setServer(id: UUID?) {
		val server = serverRepository.storedServers.value
			.firstOrNull { it.id == id }

		// A code only works on the server that issued it
		if (server != _server.value) stopQuickConnect()
		_server.value = server
	}
}
