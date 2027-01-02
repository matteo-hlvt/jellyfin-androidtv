package app.crackflix.tv.requests

import app.crackflix.tv.seerr.ActiveProfile
import kotlinx.coroutines.ExperimentalForInheritanceCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.repository.UserRepository
import java.util.UUID

/**
 * The profile that uses the TV, for the request client. Whoever asks for the [value] gets it from the session itself: a copy could lag
 * behind for a moment, and a request made in that moment would be in the name of somebody else.
 *
 * @param nameServer how the request client knows a Jellyfin server.
 */
@OptIn(ExperimentalForInheritanceCoroutinesApi::class)
internal class SignedInProfile(
	private val sessions: SessionRepository,
	private val users: UserRepository,
	private val nameServer: (UUID) -> String = UUID::toString,
) : StateFlow<ActiveProfile?> {
	private val lock = Any()
	private var lastSession: Session? = null
	private var logins = 0L

	override val value: ActiveProfile?
		get() {
			val state = sessions.state.value
			val session = sessions.currentSession.value ?: return null
			val user = users.currentUser.value?.takeIf { it.id == session.userId }
			return ActiveProfile(
				serverId = nameServer(session.serverId),
				userId = session.userId.toString(),
				name = user?.name.orEmpty(),
				// While a session is replaced, the user changes before the session does.
				ready = user != null && state != SessionRepositoryState.SWITCHING_SESSION,
				loginId = loginOf(session),
				// Each time the app is left, it looks whether to sign out, and usually keeps the session as it is.
				isSettled = state == SessionRepositoryState.READY,
			)
		}

	override val replayCache: List<ActiveProfile?> get() = listOf(value)

	override suspend fun collect(collector: FlowCollector<ActiveProfile?>): Nothing {
		combine(sessions.currentSession, sessions.state, users.currentUser) { _, _, _ -> value }.distinctUntilChanged().collect(collector)
		awaitCancellation()
	}

	/** Every sign-in makes a session of its own, even for the same user with the same token. */
	private fun loginOf(session: Session): Long = synchronized(lock) {
		if (session !== lastSession) {
			lastSession = session
			logins++
		}
		logins
	}
}
