package app.crackflix.tv.requests

import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import okhttp3.Interceptor
import java.util.UUID
import kotlin.time.Duration

/**
 * The request server of this installation.
 *
 * @property client Null when this build has none, or does not say which Jellyfin server it belongs to.
 * @property isDemo Whether the answers are made up. The pages have to say so.
 * @property answerTime How long the server took for its last answer. Null until it has given one.
 * @param scope outlives every page, since the page a sign-out starts on closes at once.
 */
internal class RequestServer(
	val client: SeerrClient?,
	private val scope: CoroutineScope,
	val isDemo: Boolean = false,
	val answerTime: StateFlow<Duration?> = MutableStateFlow(null),
) {
	private val _changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

	/** Something was requested or taken back in the app, so what pages say about titles may be out of date. */
	val changes: SharedFlow<Unit> = _changes.asSharedFlow()

	fun onChange() {
		_changes.tryEmit(Unit)
	}

	/**
	 * Whether the profile can use the server, after finding out if that is not known yet. Pages other than the section itself ask this
	 * before they load, because the app can be restored on any of them. When they cannot go on, the section says why and what to do.
	 */
	suspend fun isReady(): Boolean {
		val client = client ?: return false
		return client.state.value is SeerrState.Linked || client.connect() is SeerrState.Linked
	}

	/** Ends the connection of a profile that signs out or is removed. It has to be made and confirmed again afterwards. */
	fun forget(serverId: UUID, userId: UUID) {
		val profile = ProfileKey.of(serverId.toString(), userId.toString()) ?: return
		scope.launch { client?.signOut(profile) }
	}
}

/** Stands in for the network between the app and the request server. Only tests have one. */
internal class RequestNetwork(val server: Interceptor? = null)
