package app.crackflix.tv.requests

import app.crackflix.tv.seerr.ApprovalRequest
import app.crackflix.tv.seerr.JellyfinApprover
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.Secret
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.util.sdk.forUser
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.quickConnectApi
import org.jellyfin.sdk.model.DeviceInfo
import timber.log.Timber

/**
 * Approves the code of the request server in Jellyfin, with the session of the profile it is for and no other.
 *
 * @param connect makes a client for one session. The one the app shares changes to the next profile before the session does.
 */
internal class SessionApprover(
	private val sessions: SessionRepository,
	private val servers: AuthenticationStore,
	private val deviceInfo: DeviceInfo,
	private val connect: (address: String, token: String, device: DeviceInfo) -> ApiClient,
) : JellyfinApprover {
	override suspend fun approve(request: ApprovalRequest): Boolean = approve(request.profile, request.code)

	suspend fun approve(profile: ProfileKey, code: Secret): Boolean {
		val session = sessions.currentSession.value ?: return false
		val isTheirs = ProfileKey.of(session.serverId.toString(), session.userId.toString()) == profile
		if (!isTheirs || sessions.state.value != SessionRepositoryState.READY) return false
		val address = servers.getServer(session.serverId)?.address ?: return false

		val api = connect(address, session.accessToken, deviceInfo.forUser(session.userId))
		return try {
			withContext(Dispatchers.IO) { api.quickConnectApi.authorizeQuickConnect(code.reveal()).content }
		} catch (error: ApiClientException) {
			// Without the message, which may name the address and the code.
			Timber.w("Jellyfin did not approve the request server: ${error::class.simpleName}")
			false
		}
	}
}
