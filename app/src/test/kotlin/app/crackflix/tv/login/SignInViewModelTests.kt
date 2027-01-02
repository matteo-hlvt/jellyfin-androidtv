package app.crackflix.tv.login

import app.crackflix.tv.TestStrings
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.id
import app.crackflix.tv.offline
import app.crackflix.tv.ui.login.FormStatus
import app.crackflix.tv.ui.login.ServerStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.auth.model.AuthenticateMethod
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.AuthenticatingState
import org.jellyfin.androidtv.auth.model.AuthenticationSortBy
import org.jellyfin.androidtv.auth.model.ConnectedState
import org.jellyfin.androidtv.auth.model.ConnectingState
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.model.RequireSignInState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.ServerAdditionState
import org.jellyfin.androidtv.auth.model.ServerUnavailableState
import org.jellyfin.androidtv.auth.model.UnableToConnectState
import org.jellyfin.androidtv.auth.model.User
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.ServerUserRepository
import org.jellyfin.sdk.discovery.RecommendedServerIssue
import org.jellyfin.sdk.model.api.PublicSystemInfo
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class SignInViewModelTests : FunSpec({
	fun server(number: Int, name: String = "Server $number", version: String = "10.11.11") =
		Server(id = id(number), name = name, address = "https://$number.example.org", version = version)

	fun user(number: Int, name: String, lastUsed: Long = 0, token: String? = "token") =
		PrivateUser(id = id(number), serverId = id(1), name = name, accessToken = token, imageTag = null, lastUsed = lastUsed)

	class Servers(stored: List<Server>) : ServerRepository {
		override val storedServers = MutableStateFlow(stored)
		override val discoveredServers = MutableStateFlow(emptyList<Server>())
		override val currentServer = MutableStateFlow<Server?>(null)

		/** What answers at an address. Nothing does by default. */
		val network = mutableMapOf<String, Server>()
		var issues: List<RecommendedServerIssue> = emptyList()
		var searches = 0

		override suspend fun loadStoredServers() = Unit
		override suspend fun loadDiscoveryServers() {
			searches++
		}

		override fun setCurrentServer(server: Server?) = Unit
		override fun addServer(address: String): Flow<ServerAdditionState> = flow {
			emit(ConnectingState(address))
			val server = network[address] ?: return@flow emit(UnableToConnectState(mapOf(address to issues)))
			storedServers.value = storedServers.value.filterNot { it.id == server.id } + server
			emit(ConnectedState(server.id, PublicSystemInfo()))
		}

		override suspend fun getServer(id: UUID, eagerUpdate: Boolean): Server? = updated ?: storedServers.value.find { it.id == id }

		/** What the network says about a server. Nothing by default. */
		var updated: Server? = null
		override suspend fun updateServer(server: Server, force: Boolean): Boolean {
			val updated = updated ?: return false
			// As in the app: observers keep the old one, because it equals the new one
			storedServers.value = listOf(updated)
			return true
		}
		override suspend fun deleteServer(server: UUID): Boolean {
			storedServers.value = storedServers.value.filterNot { it.id == server }
			return true
		}
	}

	class Users(val stored: MutableList<PrivateUser>) : ServerUserRepository {
		override fun getStoredServerUsers(server: Server) = stored.filter { it.serverId == server.id }
		override suspend fun getPublicServerUsers(server: Server) = error("Only profiles on this TV are shown")
		override fun deleteStoredUser(user: PrivateUser) {
			stored.remove(user)
		}
	}

	class SignIn(
		stored: List<Server> = listOf(server(1)),
		users: List<PrivateUser> = emptyList(),
		private val expected: String? = null,
		private val last: UUID? = id(1),
	) {
		val servers = Servers(stored)
		val users = Users(users.toMutableList())
		var sortBy = AuthenticationSortBy.LAST_USE

		/** Server and user of each profile that was taken off the TV. */
		val removed = mutableListOf<Pair<UUID, UUID>>()
		var latency: Duration? = 12.milliseconds
		var drawn = 1
		var onAuthenticate: () -> Flow<LoginState> = { flowOf(AuthenticatingState, AuthenticatedState) }

		val viewModel by lazy {
			SignInViewModel(
				serverId = last,
				servers = servers,
				users = this.users,
				authentication = object : AuthenticationRepository {
					override fun authenticate(server: Server, method: AuthenticateMethod) = onAuthenticate()
					override fun logout(user: User) = error("Not used")
					override fun getUserImageUrl(server: Server, user: User): String? = null
				},
				check = object : ServerCheck {
					override suspend fun ping(address: String) = latency
					override suspend fun splashUrl(address: String) = "$address/splash?$drawn"
				},
				deployment = Deployment(serverUrl = expected),
				strings = TestStrings,
				sortBy = { sortBy },
				isOnline = { true },
				onRemove = { server, user -> removed += server to user },
			)
		}
		val state get() = viewModel.state.value
		val profiles get() = state.profiles.map { it.name }
	}

	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	test("a TV with profiles starts with them, the last one used first") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna", lastUsed = 1), user(12, "Bram", lastUsed = 5)))
			signIn.state.page shouldBe SignInPage.Profiles
			signIn.profiles.shouldContainExactly("Bram", "Anna")

			// BACK goes to the code, and from there out of the app
			signIn.viewModel.backAction(SignInPage.Profiles).shouldNotBeNull().invoke()
			signIn.state.page shouldBe SignInPage.QuickConnect
			signIn.viewModel.backAction(SignInPage.QuickConnect).shouldBeNull()
		}
	}

	test("profiles can be sorted by name") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "bram", lastUsed = 5), user(12, "Anna", lastUsed = 1)))
			signIn.sortBy = AuthenticationSortBy.ALPHABETICAL
			signIn.profiles.shouldContainExactly("Anna", "bram")
		}
	}

	test("a TV without profiles starts with the code") {
		runTest {
			SignIn().state.page shouldBe SignInPage.QuickConnect
		}
	}

	test("a new TV goes to the server the build was made for") {
		runTest {
			val signIn = SignIn(stored = emptyList(), expected = "https://1.example.org", last = null)
			signIn.state.page shouldBe SignInPage.QuickConnect
			signIn.state.expectedAddress shouldBe "https://1.example.org"
			advanceUntilIdle()
			signIn.state.problem.shouldNotBeNull() shouldContain "1.example.org"
			signIn.state.serverStatus shouldBe ServerStatus.Offline

			signIn.servers.network["https://1.example.org"] = server(1, "Home")
			signIn.viewModel.findExpectedServer()
			advanceUntilIdle()
			signIn.state.problem.shouldBeNull()
			signIn.state.server?.name shouldBe "Home"
			signIn.state.page shouldBe SignInPage.QuickConnect
		}
	}

	test("a new TV of a build without a server asks for one, and BACK leaves") {
		runTest {
			val signIn = SignIn(stored = emptyList(), last = null)
			signIn.state.page shouldBe SignInPage.Servers
			advanceUntilIdle()
			signIn.servers.searches shouldBe 1
			signIn.viewModel.backAction(SignInPage.Servers).shouldBeNull()
		}
	}

	test("a profile stays marked while the app opens it") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna")))
			signIn.viewModel.open(signIn.state.profiles.single())
			advanceUntilIdle()
			signIn.state.openingId shouldBe id(11).toString()
		}
	}

	test("a profile whose sign-in expired is sent to the code") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna")))
			signIn.onAuthenticate = { flowOf(AuthenticatingState, RequireSignInState) }
			signIn.viewModel.open(signIn.state.profiles.single())
			advanceUntilIdle()
			signIn.state.page shouldBe SignInPage.QuickConnect
			signIn.state.openingId.shouldBeNull()
			signIn.viewModel.messages.first() shouldContain "Anna"
		}
	}

	test("a server that does not answer is not mistaken for an expired sign-in") {
		runTest {
			val signIn = SignIn(stored = listOf(server(1, "Home")), users = listOf(user(11, "Anna")))
			signIn.latency = null
			listOf(RequireSignInState, ServerUnavailableState).forEach { result ->
				signIn.onAuthenticate = { flowOf(AuthenticatingState, result) }
				signIn.viewModel.open(signIn.state.profiles.single())
				advanceUntilIdle()
				signIn.state.page shouldBe SignInPage.Profiles
				signIn.state.openingId.shouldBeNull()
				signIn.viewModel.messages.first() shouldContain "Home doesn’t answer"
			}
		}
	}

	test("a removed profile is gone from the TV") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna", lastUsed = 2), user(12, "Bram", lastUsed = 1)))
			signIn.viewModel.remove(signIn.state.profiles.first())
			signIn.profiles.shouldContainExactly("Bram")
			signIn.users.stored.map { it.name }.shouldContainExactly("Bram")
			signIn.removed.shouldContainExactly(id(1) to id(11))
		}
	}

	test("BACK on the list of servers returns to the page it was opened from") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna")))
			signIn.viewModel.openServers()
			signIn.state.page shouldBe SignInPage.Servers
			signIn.viewModel.backAction(SignInPage.Servers).shouldNotBeNull().invoke()
			signIn.state.page shouldBe SignInPage.Profiles
		}
	}

	test("a server from the network is added, and shows its own profiles") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna")))
			signIn.servers.discoveredServers.value = listOf(server(1), server(2, "Attic"))
			signIn.viewModel.openServers()
			advanceUntilIdle()
			// The first one is known already
			signIn.state.foundServers.map { it.name }.shouldContainExactly("Attic")

			signIn.viewModel.open(signIn.state.foundServers.single())
			signIn.state.connectingId shouldBe id(2).toString()
			advanceUntilIdle()
			signIn.state.connectingId.shouldBeNull()
			signIn.viewModel.messages.first() shouldContain "2.example.org"

			signIn.servers.network["https://2.example.org"] = server(2, "Attic")
			signIn.viewModel.open(signIn.state.foundServers.single())
			advanceUntilIdle()
			signIn.state.server?.name shouldBe "Attic"
			signIn.state.page shouldBe SignInPage.QuickConnect
			signIn.profiles.shouldBeEmpty()
			signIn.state.savedServers.single { it.isCurrent }.name shouldBe "Attic"
			signIn.state.foundServers.shouldBeEmpty()
		}
	}

	test("a saved server that moved to another address is offered while the old one does not answer") {
		runTest {
			val moved = server(1, "Home").copy(address = "http://192.0.2.77:8096")
			val signIn = SignIn(stored = listOf(server(1, "Home")), users = listOf(user(11, "Anna")))
			signIn.servers.discoveredServers.value = listOf(moved)
			signIn.viewModel.openServers()
			val watching = launch { signIn.viewModel.watchServer() }
			runCurrent()
			// It answers, so what was found is only its local address
			signIn.state.foundServers.shouldBeEmpty()

			signIn.latency = null
			advanceTimeBy(21.seconds)
			signIn.state.savedServers.single().address shouldBe "https://1.example.org"
			val entry = signIn.state.foundServers.single()
			entry.address shouldBe moved.address
			entry.id shouldNotBe signIn.state.savedServers.single().id

			signIn.latency = 12.milliseconds
			signIn.servers.network[moved.address] = moved
			signIn.viewModel.open(entry)
			runCurrent()
			signIn.state.server?.address shouldBe moved.address
			signIn.profiles.shouldContainExactly("Anna")
			signIn.state.savedServers.single().address shouldBe moved.address
			signIn.state.foundServers.shouldBeEmpty()
			watching.cancel()
		}
	}

	test("the picture of the server is looked up every time the page opens") {
		runTest {
			val signIn = SignIn()
			suspend fun open() = launch { signIn.viewModel.watchServer() }.also { runCurrent() }.cancel()
			open()
			signIn.state.server?.splash.shouldBeNull()

			signIn.servers.updated = server(1).copy(splashscreenEnabled = true)
			open()
			signIn.state.server?.splash?.url shouldBe "https://1.example.org/splash?1"

			signIn.drawn = 2
			open()
			signIn.state.server?.splash?.url shouldBe "https://1.example.org/splash?2"

			signIn.servers.updated = server(1)
			open()
			signIn.state.server?.splash.shouldBeNull()
		}
	}

	test("the user name and password in an address are used but never shown") {
		runTest {
			val secret = "https://tvuser:hunter2@1.example.org"
			val signIn = SignIn(stored = emptyList(), expected = secret, last = null)
			signIn.servers.discoveredServers.value = listOf(server(2))
			signIn.viewModel.openServers()
			advanceUntilIdle()
			val entry = signIn.state.foundServers.first()
			entry.address shouldBe "https://1.example.org"

			signIn.servers.network[secret] = server(1).copy(address = secret)
			signIn.viewModel.open(entry)
			advanceUntilIdle()
			signIn.state.server?.address shouldBe secret
			signIn.state.savedServers.single().address shouldBe "https://1.example.org"
			signIn.state.foundServers.map { it.name }.shouldContainExactly("Server 2")

			signIn.viewModel.connect("tvuser:hunter2@media.example.org")
			advanceUntilIdle()
			signIn.state.addressStatus.shouldBeInstanceOf<FormStatus.Failed>().reason shouldNotContain "hunter2"
		}
	}

	test("servers that were found keep their place when the network is searched again") {
		runTest {
			val signIn = SignIn()
			signIn.viewModel.openServers()
			signIn.servers.discoveredServers.value = listOf(server(2), server(3))
			advanceUntilIdle()
			signIn.servers.discoveredServers.value = listOf(server(3))
			advanceUntilIdle()
			signIn.servers.discoveredServers.value = listOf(server(3), server(4))
			advanceUntilIdle()
			signIn.state.foundServers.map { it.name }.shouldContainExactly("Server 2", "Server 3", "Server 4")
		}
	}

	test("a typed address explains why it does not work") {
		runTest {
			val signIn = SignIn()
			signIn.viewModel.openServers()
			signIn.viewModel.connect("media.example.org")
			signIn.state.addressStatus shouldBe FormStatus.Checking
			advanceUntilIdle()
			signIn.state.addressStatus.shouldBeInstanceOf<FormStatus.Failed>().reason shouldContain "Couldn’t reach media.example.org"

			signIn.servers.issues = listOf(RecommendedServerIssue.ServerUnreachable(offline()), RecommendedServerIssue.InvalidProductName("Emby"))
			signIn.viewModel.connect("media.example.org")
			advanceUntilIdle()
			signIn.state.addressStatus.shouldBeInstanceOf<FormStatus.Failed>().reason shouldContain "no Jellyfin server"

			signIn.viewModel.cancelConnect()
			signIn.state.addressStatus shouldBe FormStatus.Idle
		}
	}

	test("without its server there is nothing to go back to") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna")))
			signIn.viewModel.openServers()
			advanceUntilIdle()
			signIn.viewModel.remove(signIn.state.savedServers.single())
			advanceUntilIdle()
			signIn.removed.shouldContainExactly(id(1) to id(11))
			signIn.state.server.shouldBeNull()
			signIn.state.profiles.shouldBeEmpty()
			signIn.viewModel.backAction(SignInPage.Servers).shouldBeNull()
		}
	}

	test("a server that is too old says so") {
		runTest {
			val problem = SignIn(stored = listOf(server(1, "Home", version = "10.8.13"))).state.problem
			problem.shouldNotBeNull() shouldContain "Home runs Jellyfin 10.8.13"
		}
	}

	test("the status follows the server while the pages are visible") {
		runTest {
			val signIn = SignIn()
			signIn.state.serverStatus shouldBe ServerStatus.Unknown
			val watching = launch { signIn.viewModel.watchServer() }
			runCurrent()
			signIn.state.serverStatus shouldBe ServerStatus.Online(12)
			signIn.latency = null
			advanceTimeBy(21.seconds)
			signIn.state.serverStatus shouldBe ServerStatus.Offline
			watching.cancel()
		}
	}

	test("a second profile replaces the first one that was picked") {
		runTest {
			val signIn = SignIn(users = listOf(user(11, "Anna", lastUsed = 2), user(12, "Bram", lastUsed = 1)))
			val answer = CompletableDeferred<LoginState>()
			signIn.onAuthenticate = { flow { emit(answer.await()) } }
			signIn.viewModel.open(signIn.state.profiles[0])
			runCurrent()
			signIn.onAuthenticate = { flowOf(AuthenticatingState, AuthenticatedState) }
			signIn.viewModel.open(signIn.state.profiles[1])
			answer.complete(RequireSignInState)
			advanceUntilIdle()
			signIn.state.openingId shouldBe id(12).toString()
			signIn.state.page shouldBe SignInPage.Profiles
		}
	}
})
