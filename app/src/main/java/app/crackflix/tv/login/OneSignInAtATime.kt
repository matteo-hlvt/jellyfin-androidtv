package app.crackflix.tv.login

import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.androidtv.auth.model.AuthenticateMethod
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository

/**
 * Lets people sign in one after the other, whichever page or way they use. The code for a new account is on the same page as the
 * profiles, so somebody can approve it while somebody else picks a profile. Both would share one API client, user and session, and the
 * app would open with a mix of two people.
 *
 * Whoever comes first goes on. The other one waits, and gets their turn only when the first did not get in.
 */
class OneSignInAtATime(
	private val repository: AuthenticationRepository,
	private val sessions: SessionRepository,
) : AuthenticationRepository by repository {
	private val turn = Mutex()

	override fun authenticate(server: Server, method: AuthenticateMethod) = flow {
		turn.withLock {
			// The app is opening for somebody else
			if (sessions.currentSession.value != null) return@flow
			try {
				emitAll(repository.authenticate(server, method))
			} finally {
				// Somebody who turned back halfway leaves nothing behind
				if (sessions.currentSession.value == null) sessions.destroyCurrentSession()
			}
		}
	}
}
