package app.crackflix.tv.login

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.login.FormStatus
import app.crackflix.tv.ui.login.SavedProfile
import app.crackflix.tv.ui.login.ServerEntry
import app.crackflix.tv.ui.login.ServerStatus
import app.crackflix.tv.ui.model.Art
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.model.ApiClientErrorLoginState
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.AuthenticationSortBy
import org.jellyfin.androidtv.auth.model.AutomaticAuthenticateMethod
import org.jellyfin.androidtv.auth.model.ConnectedState
import org.jellyfin.androidtv.auth.model.ConnectingState
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.model.RequireSignInState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.ServerUnavailableState
import org.jellyfin.androidtv.auth.model.ServerVersionNotSupported
import org.jellyfin.androidtv.auth.model.UnableToConnectState
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.ServerUserRepository
import org.jellyfin.sdk.discovery.RecommendedServerIssue
import timber.log.Timber
import java.io.IOException
import java.util.UUID
import kotlin.time.Duration.Companion.seconds

/**
 * Finds the server to sign in to and the profiles this TV has for it.
 *
 * @param serverId the server used last. Null when this TV has none yet, which leads to the one the build was made for, or else to
 * the list of servers.
 * @param sortBy how the owner of the TV wants profiles to be sorted
 */
class SignInViewModel(
	serverId: UUID?,
	private val servers: ServerRepository,
	private val users: ServerUserRepository,
	private val authentication: AuthenticationRepository,
	private val check: ServerCheck,
	private val deployment: Deployment,
	private val strings: Strings,
	private val sortBy: () -> AuthenticationSortBy,
	private val isOnline: () -> Boolean,
	private val onRemove: (server: UUID, user: UUID) -> Unit = { _, _ -> },
) : ViewModel() {
	private val _state = MutableStateFlow(SignInState())
	val state = _state.asStateFlow()

	private val _messages = Channel<String>(Channel.BUFFERED)

	/** Failures that do not belong to anything on the page. */
	val messages = _messages.receiveAsFlow()

	/** The page BACK on the list of servers returns to. */
	private var pageBeforeServers: SignInPage? = null
	private var connecting: Job? = null
	private var opening: Job? = null
	private var searching: Job? = null

	/** Servers that were found, by id. They stay in their place when the network is searched again. */
	private val found = LinkedHashMap<UUID, Server>()

	init {
		servers.storedServers.onEach { showServers() }.launchIn(viewModelScope)
		servers.discoveredServers.onEach { answers ->
			answers.associateByTo(found) { it.id }
			showServers()
		}.launchIn(viewModelScope)

		val server = servers.storedServers.value.find { it.id == serverId }
		if (server != null) use(server) else if (deployment.serverUrl != null) findExpectedServer() else openServers()
	}

	/** Keeps what is known about the server up to date for as long as it runs. */
	suspend fun watchServer() = state.map { it.server?.address }.distinctUntilChanged().collectLatest { address ->
		if (address == null) return@collectLatest
		refreshServer()
		while (true) {
			val latency = check.ping(address)
			val status = if (latency == null) ServerStatus.Offline else ServerStatus.Online(latency.inWholeMilliseconds.toInt())
			_state.update { it.copy(serverStatus = status) }
			showServers()
			delay(PingInterval)
		}
	}

	// Pages

	fun openQuickConnect() = show(SignInPage.QuickConnect)

	fun openProfiles() = show(SignInPage.Profiles)

	fun openServers() {
		pageBeforeServers = _state.value.page.takeIf { it != SignInPage.Servers && _state.value.server != null }
		show(SignInPage.Servers)
		search()
	}

	/** Leaving the profiles also gives up on the one that was picked. */
	private fun show(page: SignInPage) {
		stopOpening()
		_state.update { it.copy(page = page, password = null) }
	}

	/** What BACK does on the current page. Null leaves the app. */
	fun backAction(page: SignInPage): (() -> Unit)? = when (page) {
		SignInPage.QuickConnect -> null
		SignInPage.Profiles -> ::openQuickConnect
		SignInPage.Servers -> pageBeforeServers?.let { previous -> { cancelConnect(); _state.update { it.copy(page = previous) } } }
	}

	// Profiles

	/** Signs [profile] in with what is stored on this TV. */
	fun open(profile: SavedProfile) {
		val server = currentServer() ?: return
		val user = users.getStoredServerUsers(server).find { it.id.toString() == profile.id } ?: return showProfiles(server)
		opening?.cancel()
		_state.update { it.copy(openingId = profile.id) }
		opening = authentication.authenticate(server, AutomaticAuthenticateMethod(user)).onEach { result ->
			when (result) {
				// The activity continues as soon as there is a session
				AuthenticatingState, AuthenticatedState -> return@onEach
				// Also the answer when the stored sign-in could not be checked
				RequireSignInState -> {
					val isUnreachable = user.accessToken != null && check.ping(server.address) == null
					if (isUnreachable) say(R.string.crackflix_sign_in_unreachable, server.name) else askToSignInAgain(user)
				}

				ServerUnavailableState -> say(R.string.crackflix_sign_in_unreachable, server.name)
				is ServerVersionNotSupported -> _messages.send(outdated(result.server))
				is ApiClientErrorLoginState -> say(R.string.crackflix_sign_in_failed, server.name)
			}
			_state.update { it.copy(openingId = null) }
		}.launchIn(viewModelScope)
	}

	private fun stopOpening() {
		opening?.cancel()
		_state.update { it.copy(openingId = null) }
	}

	private suspend fun askToSignInAgain(user: PrivateUser) {
		say(R.string.crackflix_sign_in_expired, user.name)
		openQuickConnect()
	}

	/** Takes [profile] and its sign-in off this TV. */
	fun remove(profile: SavedProfile) {
		val server = currentServer() ?: return
		if (_state.value.openingId == profile.id) stopOpening()
		users.getStoredServerUsers(server).find { it.id.toString() == profile.id }?.let(::remove)
		showProfiles(server)
	}

	private fun remove(user: PrivateUser) {
		users.deleteStoredUser(user)
		onRemove(user.serverId, user.id)
	}

	fun askPassword(userName: String? = null) = _state.update { it.copy(password = PasswordRequest(userName)) }

	fun closePassword() = _state.update { it.copy(password = null) }

	// Servers

	/** Looks for servers on the network. */
	fun search() {
		if (searching?.isActive == true) return
		searching = viewModelScope.launch {
			_state.update { it.copy(isSearching = true, isOffline = !isOnline()) }
			try {
				servers.loadDiscoveryServers()
			} catch (error: IOException) {
				Timber.w(error, "Unable to look for servers")
			}
			_state.update { it.copy(isSearching = false) }
		}
	}

	fun open(entry: ServerEntry) {
		val stored = servers.storedServers.value.find { it.id.toString() == entry.id }
		if (stored != null) return use(stored)
		val address = if (entry.id == ExpectedServer) deployment.serverUrl.orEmpty() else entry.address
		connect(address, entry.id)
	}

	/** Connects to an address that was typed. */
	fun connect(address: String) = connect(address, id = null)

	fun cancelConnect() {
		connecting?.cancel()
		_state.update { it.copy(connectingId = null, addressStatus = FormStatus.Idle) }
	}

	/** Takes a server and all of its profiles off this TV. */
	fun remove(entry: ServerEntry) {
		viewModelScope.launch {
			servers.storedServers.value.find { it.id.toString() == entry.id }?.let(users::getStoredServerUsers)?.forEach(::remove)
			servers.deleteServer(UUID.fromString(entry.id))
			if (_state.value.server?.id?.toString() == entry.id) {
				pageBeforeServers = null
				_state.update { it.copy(server = null, profiles = emptyList(), problem = null, serverStatus = ServerStatus.Unknown) }
			}
		}
	}

	/** Tries again to find the server this build was made for. */
	fun findExpectedServer() {
		val address = deployment.serverUrl ?: return
		_state.update { it.copy(expectedAddress = address, problem = null, serverStatus = ServerStatus.Unknown) }
		connecting?.cancel()
		connecting = viewModelScope.launch {
			val reason = add(address) ?: return@launch
			_state.update { it.copy(problem = reason, serverStatus = ServerStatus.Offline) }
		}
	}

	private fun connect(address: String, id: String?) {
		connecting?.cancel()
		_state.update { it.copy(connectingId = id, addressStatus = if (id == null) FormStatus.Checking else FormStatus.Idle) }
		connecting = viewModelScope.launch {
			val reason = add(address) ?: return@launch
			if (id != null) _messages.send(reason)
			_state.update { it.copy(connectingId = null, addressStatus = if (id == null) FormStatus.Failed(reason) else FormStatus.Idle) }
		}
	}

	/** Adds the server at [address] and continues with it. Returns why that did not work. */
	private suspend fun add(address: String): String? {
		val result = servers.addServer(address)
			.catch { error ->
				Timber.e(error, "Unable to add the server")
				emit(UnableToConnectState(emptyMap()))
			}
			.first { it !is ConnectingState }
		val server = (result as? ConnectedState)?.let { connected -> servers.storedServers.value.find { it.id == connected.id } }
		if (server != null) use(server)
		if (server != null) return null
		return reasonOf((result as? UnableToConnectState)?.addressCandidates.orEmpty().values.flatten(), hostOf(address))
	}

	private fun reasonOf(issues: List<RecommendedServerIssue>, host: String): String {
		val version = issues.firstNotNullOfOrNull { (it as? RecommendedServerIssue.UnsupportedServerVersion)?.version }
		return when {
			version != null ->
				strings[R.string.crackflix_sign_in_outdated, host, version.toString(), ServerRepository.minimumServerVersion.toString()]
			issues.any { it is RecommendedServerIssue.InvalidProductName } -> strings[R.string.crackflix_server_not_jellyfin, host]
			issues.any { it is RecommendedServerIssue.SecureConnectionFailed } -> strings[R.string.crackflix_server_insecure, host]
			else -> strings[R.string.crackflix_server_unreachable, host]
		}
	}

	private fun use(server: Server) {
		opening?.cancel()
		pageBeforeServers = null
		_state.update {
			it.copy(
				server = describe(server),
				problem = problemOf(server),
				serverStatus = ServerStatus.Unknown,
				openingId = null,
				password = null,
				connectingId = null,
				addressStatus = FormStatus.Idle,
			)
		}
		showServers()
		showProfiles(server)
		if (_state.value.profiles.isEmpty()) openQuickConnect() else openProfiles()
	}

	private suspend fun refreshServer() {
		val server = currentServer() ?: return
		// Also when it was asked a moment ago: this page shows what its owner changes, such as the picture.
		if (!servers.updateServer(server, force = true)) return
		servers.loadStoredServers()
		// Not from the stored servers: a server equals its earlier self, so that flow keeps the old one.
		val updated = servers.getServer(server.id) ?: return
		_state.update { it.copy(server = describe(updated), problem = problemOf(updated)) }
		if (!updated.splashscreenEnabled) return
		val splash = Art(url = check.splashUrl(updated.address), seed = updated.name)
		_state.update { if (it.server?.address == updated.address) it.copy(server = it.server.copy(splash = splash)) else it }
	}

	private fun showProfiles(server: Server) {
		val stored = users.getStoredServerUsers(server)
		val isByLastUse = sortBy() == AuthenticationSortBy.LAST_USE
		val sorted = if (isByLastUse) stored.sortedByDescending { it.lastUsed } else stored.sortedBy { it.name.lowercase() }
		val profiles = sorted.map { user ->
			SavedProfile(
				id = user.id.toString(),
				name = user.name,
				picture = authentication.getUserImageUrl(server, user)?.let { Art(url = it, seed = user.name) },
			)
		}
		_state.update { it.copy(profiles = profiles) }
	}

	private fun showServers() = _state.update { state ->
		val saved = servers.storedServers.value
		val expected = deployment.serverUrl?.takeIf { address -> saved.none { it.address == address } }
			?.let { ServerEntry(id = ExpectedServer, name = hostOf(it), address = withoutCredentials(it)) }
		state.copy(
			savedServers = saved.map { entryOf(it).copy(isCurrent = it.id == state.server?.id) },
			foundServers = listOfNotNull(expected) + found.values.mapNotNull { state.foundEntryOf(it, saved) },
		)
	}

	/**
	 * Null for a server the user has no use for, because it is saved already. One that moved to another address has the id of the saved
	 * one. It is offered only while the saved address does not answer: a server that is used through the internet has a local address too.
	 */
	private fun SignInState.foundEntryOf(found: Server, saved: List<Server>): ServerEntry? {
		val entry = entryOf(found)
		return when {
			saved.any { it.address == found.address } -> null
			saved.none { it.id == found.id } -> entry
			found.id == server?.id && serverStatus == ServerStatus.Offline -> entry.copy(id = "moved-${entry.id}")
			else -> null
		}
	}

	private fun entryOf(server: Server) = ServerEntry(id = server.id.toString(), name = server.name, address = withoutCredentials(server.address))

	/** With the picture that is on the page already. [refreshServer] looks for a newer one. */
	private fun describe(server: Server) = SignInServer(
		id = server.id,
		name = server.name,
		address = server.address,
		splash = _state.value.server?.takeIf { server.splashscreenEnabled && it.id == server.id && it.address == server.address }?.splash,
	)

	private fun problemOf(server: Server) = when {
		server.version != null && !server.versionSupported -> outdated(server)
		!server.setupCompleted -> strings[R.string.crackflix_sign_in_setup, server.name]
		else -> null
	}

	private fun outdated(server: Server) =
		strings[R.string.crackflix_sign_in_outdated, server.name, server.version.orEmpty(), ServerRepository.minimumServerVersion.toString()]

	private fun currentServer() = servers.storedServers.value.find { it.id == _state.value.server?.id }

	private suspend fun say(message: Int, vararg args: Any) = _messages.send(strings.get(message, *args))

	private companion object {
		val PingInterval = 20.seconds

		/** Id of the server this build was made for, while it is not saved. */
		const val ExpectedServer = "expected"
	}
}
