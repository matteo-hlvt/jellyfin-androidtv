package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Delay
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import java.time.Instant
import kotlin.coroutines.CoroutineContext

internal const val JELLYFIN = "77777777777777777777777777777777"
internal val ORIGIN = checkNotNull(SeerrOrigin.parse("https://seerr.example.com"))

/** The day on which the fake answers. */
private val now = Instant.parse("2026-06-01T12:00:00Z")

internal val maya = profile(MAYA)
internal val jonas = profile(JONAS)

internal val ActiveProfile.key get() = checkNotNull(ProfileKey.of(serverId, userId))

/** Jellyfin's SDK writes ids with hyphens and Seerr stores them without. */
private fun profile(account: FakeAccount): ActiveProfile {
	val id = checkNotNull(account.jellyfinUserId).uppercase()
	val hyphenated = Regex("(.{8})(.{4})(.{4})(.{4})(.{12})").replace(id, "$1-$2-$3-$4-$5")
	return ActiveProfile(serverId = JELLYFIN, userId = hyphenated, name = account.name, ready = true)
}

internal class MemoryStore : SessionStore {
	val entries = mutableMapOf<SessionKey, Secret>()
	var beforeSave: suspend () -> Unit = {}

	override suspend fun load(key: SessionKey) = entries[key]
	override suspend fun save(key: SessionKey, session: Secret) {
		beforeSave()
		entries[key] = session
	}

	override suspend fun remove(key: SessionKey) {
		entries.remove(key)
	}
}

/** Tells of every step the client plans, so that a test can interfere before it is taken. */
@OptIn(InternalCoroutinesApi::class)
internal class WatchedDispatcher(private val dispatcher: TestDispatcher) : CoroutineDispatcher(), Delay by dispatcher {
	var onStep: () -> Unit = {}

	override fun dispatch(context: CoroutineContext, block: Runnable) {
		dispatcher.dispatch(context, block)
		onStep()
	}
}

/** A shared TV with Maya in front of it, a fake Seerr and a Jellyfin that approves codes for whoever is active. */
internal class TestTv(
	val scope: TestScope,
	val seerr: FakeSeerr = FakeSeerr(now = { now }),
	val store: MemoryStore = MemoryStore(),
	gate: GateCredentialSource = GateCredentialSource.None,
	first: ActiveProfile? = maya,
	language: String? = null,
) {
	val profiles = MutableStateFlow(first)
	val dispatcher = WatchedDispatcher(StandardTestDispatcher(scope.testScheduler))
	val events = mutableListOf<SeerrEvent>()
	var approve: suspend (ApprovalRequest) -> Boolean = { seerr.approveCode(it.code.reveal(), it.profile.userId) }

	val client = SeerrClient(
		config = SeerrConfig(ORIGIN, JELLYFIN, language = { language }, country = { "DE" }, demoServer = seerr),
		profiles = profiles,
		sessionStore = store,
		approver = { approve(it) },
		gate = gate,
		dispatcher = dispatcher,
		onEvent = events::add,
	)

	val state get() = client.state.value

	suspend fun link(): LinkResult {
		client.connect()
		return client.link(checkNotNull(client.offerLink()) { "Cannot link in $state" })
	}

	suspend fun linked(): TestTv = apply { link().shouldBeInstanceOf<LinkResult.Linked>() }

	fun prepare(draft: RequestDraft): RequestConfirmation =
		client.requests.prepare(draft).shouldBeInstanceOf<PrepareResult.Ready>().confirmation

	suspend fun submit(draft: RequestDraft): SubmitResult = client.requests.submit(prepare(draft))

	fun posts() = seerr.writes.filter { it.method == "POST" }
}

/** Runs [test] in virtual time and closes the client afterwards. */
internal fun tvTest(
	first: ActiveProfile? = maya,
	gate: GateCredentialSource = GateCredentialSource.None,
	language: String? = null,
	test: suspend TestTv.() -> Unit,
) = runTest {
	val tv = TestTv(this, first = first, gate = gate, language = language)
	try {
		tv.test()
	} finally {
		tv.client.close()
	}
}

internal val saltAndIron = RequestDraft.movie(501)
internal val nightjar = RequestDraft.movie(502)
internal fun northwind(vararg seasons: Int) = RequestDraft.series(501, seasons.toSet())
