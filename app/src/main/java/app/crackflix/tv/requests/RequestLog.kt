package app.crackflix.tv.requests

import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.SeerrEvent
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.SessionKey
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import timber.log.Timber

/** Events carry no names, titles, addresses or secrets. */
internal fun logRequestEvent(event: SeerrEvent) = when (event) {
	is SeerrEvent.Call -> Timber.d("Request server: ${event.method} ${event.route} ${event.outcome}")
	is SeerrEvent.IdentityRejected -> Timber.w("Request server: ${event.where} answered for somebody else, the session was ended")
	is SeerrEvent.OwnershipViolation -> Timber.e("Request server: request ${event.requestId} was recorded for another account")
	is SeerrEvent.ForeignRequestsDropped -> Timber.w("Request server: left out ${event.count} requests of other accounts")
}

/** The sessions that may exist on this television: one for each profile that is signed in. */
internal fun AuthenticationStore.sessionKeys(origin: SeerrOrigin): List<SessionKey> = getServers().flatMap { (serverId, server) ->
	server.users.filterValues { it.accessToken != null }.keys
		.mapNotNull { userId -> ProfileKey.of(serverId.toString(), userId.toString()) }
		.map { SessionKey(it, origin) }
}
