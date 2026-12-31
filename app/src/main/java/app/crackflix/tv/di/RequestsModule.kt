package app.crackflix.tv.di

import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.requests.EncryptedSessionStore
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.RequestNetwork
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.SessionApprover
import app.crackflix.tv.requests.SignedInProfile
import app.crackflix.tv.requests.demoRequestServer
import app.crackflix.tv.requests.logRequestEvent
import app.crackflix.tv.requests.sessionKeys
import app.crackflix.tv.seerr.JellyfinApprover
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrConfig
import app.crackflix.tv.seerr.SeerrEvent
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.SessionStore
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.di.defaultDeviceInfo
import org.jellyfin.sdk.Jellyfin
import org.koin.android.ext.koin.androidContext
import org.koin.core.scope.Scope
import org.koin.dsl.module
import java.io.File
import java.util.Locale
import kotlin.time.Duration

/** Everything that talks to the request server, always in the name of the profile that is signed in. */
val requestsModule = module {
	single { RequestMapper(get()) }
	single<JellyfinApprover> {
		SessionApprover(get(), get(), get(defaultDeviceInfo)) { address, token, device ->
			get<Jellyfin>().createApi(address, token, deviceInfo = device, httpClientOptions = get())
		}
	}
	single<SessionStore> {
		val profiles = get<AuthenticationStore>()
		val origin = get<Deployment>().seerrUrl?.let(SeerrOrigin::parse)
		EncryptedSessionStore(
			folder = File(androidContext().noBackupFilesDir, "requests"),
			signedIn = { origin?.let(profiles::sessionKeys).orEmpty() },
		)
	}
	single { RequestNetwork() }
	single {
		val scope = ProcessLifecycleOwner.get().lifecycleScope
		val demo = if (get<Deployment>().hasDemoRequests) demoRequestServer(get(), get(), scope) else null
		val answerTime = MutableStateFlow<Duration?>(null)
		demo ?: RequestServer(requestClient { answerTime.value = it }, scope, answerTime = answerTime)
	}
}

private fun Scope.requestClient(onAnswer: (Duration) -> Unit): SeerrClient? {
	val deployment = get<Deployment>()
	return SeerrClient(
		config = SeerrConfig(
			origin = deployment.seerrUrl?.let(SeerrOrigin::parse) ?: return null,
			jellyfinServerId = deployment.seerrServerId?.toString() ?: return null,
			language = { Locale.getDefault().language },
			country = { Locale.getDefault().country },
			demoServer = get<RequestNetwork>().server,
		),
		profiles = SignedInProfile(get(), get()),
		sessionStore = get(),
		approver = get(),
		onEvent = { event ->
			logRequestEvent(event)
			if (event is SeerrEvent.Call) event.took?.let(onAnswer)
		},
	)
}
