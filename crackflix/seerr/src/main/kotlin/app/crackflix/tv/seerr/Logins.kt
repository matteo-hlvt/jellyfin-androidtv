package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.http.SeerrHttp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.job
import kotlinx.coroutines.launch

/**
 * Follows the active profile and owns the current [Login].
 *
 * Being told about a change is not enough: between the change and the notification a request could still go out. So [current] always
 * compares with the app's present value first, and nothing leaves for an account without asking it at the last moment. The subscription
 * only makes sure that running work stops without being asked.
 */
internal class Logins(
	private val profiles: StateFlow<ActiveProfile?>,
	private val pairedServerId: String?,
	private val scope: CoroutineScope,
	private val http: (ProfileKey) -> SeerrHttp,
	private val endSession: (ProfileKey, List<String>) -> Unit,
) {
	private val lock = Any()
	private var generation = 0L
	private var known: ActiveProfile? = null
	private var login: Login? = null
	private var closed = false

	private val mutableState = MutableStateFlow<SeerrState>(SeerrState.NoProfile)
	val state: StateFlow<SeerrState> = mutableState.asStateFlow()

	init {
		// Unconfined usually runs the switch on the thread that changes the profile, before that thread goes on. Not always: if the app
		// changes it inside a coroutine that was started without a dispatch, the switch waits until that one suspends.
		scope.launch(Dispatchers.Unconfined) { profiles.collect { current() } }
	}

	fun current(): Login? = update(restart = null)

	/** Ends [login] even though the app still names the same profile. Leaves the next one alone if it is over already. */
	fun restart(login: Login) {
		update(restart = login)
	}

	fun isCurrent(login: Login): Boolean = current() === login

	fun ensureCurrent(login: Login) {
		if (!isCurrent(login)) throw LoginEndedException()
	}

	/**
	 * Sends a call as soon as the app is sure about its session. Whatever changes something on the server goes through here.
	 *
	 * @param mayLeave see [SeerrHttp.sendIf].
	 */
	suspend fun sendWhenSettled(login: Login, call: ApiCall, mayLeave: (session: Long) -> Boolean): Reply? {
		while (true) {
			profiles.first { it == null || it.isSettled }
			var isSettled = false
			val reply = login.http.sendIf(call) { session ->
				isSettled = profiles.value.let { it == null || it.isSettled }
				isSettled && mayLeave(session)
			}
			if (reply != null || isSettled) return reply
		}
	}

	/** Sends a call that needs no verified account. It neither leaves nor returns once [login] is over. */
	suspend fun send(login: Login, call: ApiCall): Reply {
		val reply =
			if (call.method == Method.GET) login.http.sendIf(call) { isCurrent(login) }
			else sendWhenSettled(login, call) { isCurrent(login) }
		ensureCurrent(login)
		// A login that is over does not come back, so if the call was held back, the line above has thrown.
		return checkNotNull(reply)
	}

	/** Shows a state unless the login it belongs to is over. */
	fun publish(login: Login, state: SeerrState) {
		if (!isCurrent(login)) return
		synchronized(lock) { if (this.login === login) mutableState.value = state }
	}

	fun close() {
		val ended = synchronized(lock) {
			closed = true
			login.also {
				login = null
				mutableState.value = SeerrState.NoProfile
			}
		}
		ended?.end()
	}

	private fun update(restart: Login?): Login? {
		var ended: Login? = null
		val current = synchronized(lock) {
			// A look at the session changes nothing about whose login this is.
			val active = profiles.value?.copy(isSettled = true)
			if (!closed && (active != known || (restart != null && restart === login))) {
				ended = login
				known = active
				generation++
				login = active?.let { create(it, generation) }
				mutableState.value = login?.initialState() ?: SeerrState.NoProfile
			}
			login
		}
		// Outside the lock: ending work runs code of whoever waits for it.
		ended?.end()
		return current
	}

	private fun create(active: ActiveProfile, generation: Long): Login? {
		if (!active.ready) return null
		val profile = ProfileKey.of(active.serverId, active.userId) ?: return null
		return Login(
			generation = generation,
			active = active,
			profile = profile,
			isPaired = profile.serverId == pairedServerId,
			http = http(profile),
			scope = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext.job)),
			endSession = endSession,
		)
	}

	private fun Login.initialState() =
		if (isPaired) SeerrState.NotChecked(profile, generation) else SeerrState.OtherServer(profile, generation)
}
