package app.crackflix.tv.requests

import app.crackflix.tv.seerr.ApprovalRequest
import app.crackflix.tv.seerr.JellyfinApprover
import app.crackflix.tv.seerr.Secret
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrConfig
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.SessionKey
import app.crackflix.tv.seerr.SessionStore
import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr
import kotlinx.coroutines.CoroutineScope
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository

private const val DemoServer = "demo"
private const val DemoOrigin = "https://seerr.example.com"
private const val FirstAccount = 100
private const val Latency = 250L

/**
 * A request server with an invented catalogue, for a look at its pages where no real one can be reached. It lives in memory: nothing
 * is requested anywhere, and it starts from the beginning with every start of the app.
 */
internal fun demoRequestServer(sessions: SessionRepository, users: UserRepository, scope: CoroutineScope): RequestServer? {
	val seerr = FakeSeerr(DemoOrigin).apply { latencyMillis = Latency }
	val client = SeerrClient(
		config = SeerrConfig(SeerrOrigin.parse(DemoOrigin)!!, DemoServer, demoServer = seerr),
		// Whatever Jellyfin server is in use, the demo belongs to it.
		profiles = SignedInProfile(sessions, users) { DemoServer },
		sessionStore = ForgetfulStore,
		approver = DemoApprover(seerr) { users.currentUser.value?.name.orEmpty() },
		onEvent = ::logRequestEvent,
	)
	return RequestServer(client, scope, isDemo = true)
}

private object ForgetfulStore : SessionStore {
	override suspend fun load(key: SessionKey): Secret? = null
	override suspend fun save(key: SessionKey, session: Secret) = Unit
	override suspend fun remove(key: SessionKey) = Unit
}

/** Approves codes in place of Jellyfin, which knows nothing of the demo. Profiles get an account with a few requests on it. */
private class DemoApprover(private val seerr: FakeSeerr, private val name: () -> String) : JellyfinApprover {
	private val accounts = mutableMapOf<String, Int>()

	override suspend fun approve(request: ApprovalRequest): Boolean {
		val user = request.profile.userId
		if (user !in accounts) addAccount(user)
		return seerr.approveCode(request.code.reveal(), user)
	}

	private fun addAccount(user: String) {
		val id = FirstAccount + accounts.size
		accounts[user] = id
		seerr.setAccount(FakeAccount(id, user, name(), movieLimit = 5, seasonLimit = 8))
		seerr.addRequest(id, "movie", SaltAndIron).also(seerr::complete)
		seerr.addRequest(id, "tv", NorthwindCounty, seasons = listOf(1, 2)).also(seerr::complete)
		seerr.addRequest(id, "movie", Lamplighter).also(seerr::decline)
		seerr.addRequest(id, "movie", Nightjar).also { seerr.download(it, progress = .42) }
		seerr.addRequest(id, "movie", PaperHarbour)
	}

	private companion object {
		const val SaltAndIron = 501
		const val Nightjar = 502
		const val Lamplighter = 503
		const val PaperHarbour = 505
		const val NorthwindCounty = 501
	}
}
