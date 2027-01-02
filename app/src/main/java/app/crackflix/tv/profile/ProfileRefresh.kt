package app.crackflix.tv.profile

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.userApi
import org.jellyfin.sdk.model.api.UserDto
import timber.log.Timber

/**
 * Keeps the name and picture of the profile up to date. People change them elsewhere, while a TV stays signed in for months, and the
 * original client only asks for them when somebody signs in or the app starts.
 */
class ProfileRefresh(
	private val api: ApiClient,
	private val sessions: SessionRepository,
	private val users: UserRepository,
	private val store: AuthenticationStore,
) {
	/** Looks every time the app comes on screen, and when another profile takes over. */
	suspend fun whileVisible(lifecycle: Lifecycle) = lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
		sessions.currentSession.filterNotNull().collectLatest(::refresh)
	}

	private suspend fun refresh(session: Session) {
		val user = try {
			withContext(Dispatchers.IO) { api.userApi.getCurrentUser().content }
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to refresh the profile")
			return
		}
		// Somebody else may have signed in while the server answered.
		val current = users.currentUser.value
		if (sessions.currentSession.value != session || user.id != session.userId || current?.id != user.id) return

		if (current.name != user.name || current.primaryImageTag != user.primaryImageTag) users.setCurrentUser(user)
		withContext(Dispatchers.IO) { remember(session, user) }
	}

	/** The profile picker shows what this TV knows, because it has nobody to ask the server for. */
	private fun remember(session: Session, user: UserDto) {
		val known = store.getUser(session.serverId, user.id) ?: return
		val updated = known.copy(name = user.name ?: known.name, imageTag = user.primaryImageTag)
		if (updated != known) store.putUser(session.serverId, user.id, updated)
	}
}
