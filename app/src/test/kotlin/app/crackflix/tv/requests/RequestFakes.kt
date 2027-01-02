package app.crackflix.tv.requests

import app.crackflix.tv.id
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.Secret
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrConfig
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.SessionKey
import app.crackflix.tv.seerr.SessionStore
import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr
import app.crackflix.tv.server.FakeJellyfin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.repository.UserRepositoryImpl
import org.jellyfin.sdk.model.api.UserDto
import java.time.Instant
import java.util.UUID
import kotlin.time.Duration

class FakeSessions : SessionRepository {
	override val currentSession = MutableStateFlow<Session?>(null)
	override val state = MutableStateFlow(SessionRepositoryState.READY)

	override suspend fun restoreSession(destroyOnly: Boolean) = Unit
	override suspend fun switchCurrentSession(serverId: UUID, userId: UUID) = true
	override fun destroyCurrentSession() {
		currentSession.value = null
	}
}

typealias FakeUsers = UserRepositoryImpl

private val fixture = FakeJellyfin()
val anna: UserDto = fixture.userA
val bram: UserDto = fixture.userB

/** Signs [anna] and [bram] in and out in the order the app does it. */
internal class SignedInFakes {
	val sessions = FakeSessions()
	val users: UserRepository = FakeUsers()
	val profile = SignedInProfile(sessions, users)

	fun signIn(user: UserDto, server: UUID = id(1)) {
		users.setCurrentUser(user)
		sessions.currentSession.value = Session(user.id, server, "token-${user.name}")
	}

	fun signOut() {
		users.setCurrentUser(null)
		sessions.currentSession.value = null
	}
}

private class MemoryStore : SessionStore {
	private val sessions = mutableMapOf<SessionKey, Secret>()

	override suspend fun load(key: SessionKey) = sessions[key]
	override suspend fun save(key: SessionKey, session: Secret) = sessions.set(key, session)
	override suspend fun remove(key: SessionKey) {
		sessions -= key
	}
}

/**
 * A television with [anna] in front of it and a request server that answers in the virtual time of [scope]. It has an account for her
 * and one for [bram], numbered [AnnasAccount] and [BramsAccount]. Close it at the end of the test.
 */
internal class RequestFixture(scope: TestScope, now: () -> Instant = Instant::now) : AutoCloseable {
	val seerr = FakeSeerr(now = now)
	private val signedIn = SignedInFakes()

	val client = SeerrClient(
		config = SeerrConfig(checkNotNull(SeerrOrigin.parse("https://seerr.example.com")), id(1).toString(), demoServer = seerr),
		profiles = signedIn.profile,
		sessionStore = MemoryStore(),
		approver = { seerr.approveCode(it.code.reveal(), it.profile.userId) },
		dispatcher = StandardTestDispatcher(scope.testScheduler),
	)
	val profileName: String get() = signedIn.profile.value?.name.orEmpty()
	val answerTime = MutableStateFlow<Duration?>(null)
	val server = RequestServer(client, scope.backgroundScope, answerTime = answerTime)

	init {
		setAccount(AnnasAccount, anna)
		setAccount(BramsAccount, bram)
		signedIn.signIn(anna)
	}

	/** Gives a profile an account with other permissions or limits than the usual ones. */
	fun setAccount(id: Int, user: UserDto, change: FakeAccount.() -> FakeAccount = { this }) =
		seerr.setAccount(FakeAccount(id, user.id.toString().replace("-", ""), user.name.orEmpty()).change())

	fun signIn(user: UserDto, server: UUID = id(1)) = signedIn.signIn(user, server)
	fun signOut() = signedIn.signOut()

	/** Connects the account of whoever is signed in. */
	suspend fun link() {
		client.connect()
		check(client.link(checkNotNull(client.offerLink()) { "Cannot link in ${client.state.value}" }) is LinkResult.Linked)
	}

	override fun close() = client.close()

	companion object {
		const val AnnasAccount = 21
		const val BramsAccount = 22
	}
}
