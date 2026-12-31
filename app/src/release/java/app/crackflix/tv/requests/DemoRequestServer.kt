package app.crackflix.tv.requests

import kotlinx.coroutines.CoroutineScope
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository

/** Only debug builds have a demo. */
@Suppress("UNUSED_PARAMETER", "FunctionOnlyReturningConstant")
internal fun demoRequestServer(sessions: SessionRepository, users: UserRepository, scope: CoroutineScope): RequestServer? = null
