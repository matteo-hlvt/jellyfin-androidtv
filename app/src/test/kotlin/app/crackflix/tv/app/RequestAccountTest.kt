package app.crackflix.tv.app

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.CancelResult
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.PrepareResult
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.RequestConfirmation
import app.crackflix.tv.seerr.RequestDraft
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SubmitResult
import app.crackflix.tv.seerr.UnlinkedReason
import kotlinx.coroutines.runBlocking
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.sdk.model.api.UserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/** Requests belong to whoever is signed in on the television. These tests go through the sign-in code of the app itself. */
class RequestAccountTest : AppTest() {
	private val client: SeerrClient get() = koin<RequestServer>().client!!
	private val storedSessions get() = File(application.noBackupFilesDir, "requests").listFiles().orEmpty().size
	private val movie = RequestDraft.movie(tmdbId = 502)

	@Before
	fun setUp() = setUpRequests()

	private fun use(user: UserDto) {
		store(user)
		signIn(user)
	}

	private fun profileOf(user: UserDto) = ProfileKey.of(jellyfin.serverId.toString(), user.id.toString())

	private fun connect(): SeerrState = runBlocking { client.connect() }

	private fun link(): LinkResult {
		assertTrue(connect() is SeerrState.NotLinked)
		return runBlocking { client.link(client.offerLink()!!) }
	}

	private fun confirmation(draft: RequestDraft = movie): RequestConfirmation =
		(client.requests.prepare(draft) as PrepareResult.Ready).confirmation

	private fun submit(confirmation: RequestConfirmation) = runBlocking { client.requests.submit(confirmation) }

	/** The client signs out on the server in the background. */
	private fun assertNoSessionIsLeft() = waitUntil("every session has ended") { seerr.openSessions.isEmpty() && storedSessions == 0 }

	@Test
	fun everyProfileRequestsInItsOwnName() {
		use(jellyfin.userA)
		assertNull(koin<RequestServer>().answerTime.value)
		assertEquals(RequestAccounts[0], (link() as LinkResult.Linked).account.id)
		assertNotNull(koin<RequestServer>().answerTime.value)
		assertTrue(submit(confirmation()) is SubmitResult.Created)

		use(jellyfin.userB)
		assertTrue("Nothing of the last profile is left", client.state.value is SeerrState.NotChecked)
		assertEquals(RequestAccounts[1], (link() as LinkResult.Linked).account.id)
		assertTrue(submit(confirmation(RequestDraft.series(602, setOf(1)))) is SubmitResult.Created)

		assertEquals(RequestAccounts, seerr.writes.map { it.accountId })
		// Each code was approved by the profile it was for.
		assertEquals(listOf(jellyfin.userA.id, jellyfin.userB.id), jellyfin.approvedCodes.map { it.second })
	}

	@Test
	fun aConfirmationDoesNotOutliveTheProfile() {
		use(jellyfin.userA)
		link()
		val confirmation = confirmation()
		use(jellyfin.userB)
		assertTrue(submit(confirmation) is SubmitResult.Refused)
		link()
		assertTrue("Not in the name of the next profile either", submit(confirmation) is SubmitResult.Refused)
		use(jellyfin.userA)
		assertTrue("Nor after the first one came back", submit(confirmation) is SubmitResult.Refused)
		assertEquals(emptyList<Any>(), seerr.writes)
	}

	@Test
	fun aSwitchWhileLinkingLinksNobody() {
		use(jellyfin.userA)
		store(jellyfin.userB)
		connect()
		jellyfin.acceptsCode = { code, user ->
			signIn(jellyfin.userB)
			seerr.approveCode(code, user.id.toString())
		}
		val result = runBlocking { client.link(client.offerLink()!!) }
		assertTrue("$result", result is LinkResult.Failed)
		// Linking ends with the login of the first profile, while the television is still on its way to the next one.
		waitUntil("the next profile is there") { (client.state.value as? SeerrState.NotChecked)?.profile == profileOf(jellyfin.userB) }
		assertNoSessionIsLeft()
	}

	@Test
	fun aProfileStaysConnectedUntilItSignsOut() {
		use(jellyfin.userA)
		link()
		use(jellyfin.userB)
		use(jellyfin.userA)
		assertTrue("Without another approval", connect() is SeerrState.Linked)
		assertEquals(1, jellyfin.approvedCodes.size)
		assertEquals(1, storedSessions)

		koin<RequestServer>().forget(jellyfin.serverId, jellyfin.userA.id)
		koin<SessionRepository>().destroyCurrentSession()
		assertNoSessionIsLeft()
		assertEquals(SeerrState.NoProfile, client.state.value)
		use(jellyfin.userA)
		assertTrue(connect() is SeerrState.NotLinked)
	}

	@Test
	fun removingProfilesEndsTheirSessions() {
		val both = listOf(jellyfin.userA, jellyfin.userB)
		both.forEach {
			use(it)
			link()
		}
		koin<SessionRepository>().destroyCurrentSession()
		both.forEach {
			koin<AuthenticationStore>().removeUser(jellyfin.serverId, it.id)
			koin<RequestServer>().forget(jellyfin.serverId, it.id)
		}
		assertNoSessionIsLeft()
	}

	@Test
	fun signingOutEndsASessionThatWasNotUsedThatDay() {
		use(jellyfin.userA)
		link()
		koin<SessionRepository>().destroyCurrentSession()
		use(jellyfin.userA)
		koin<AuthenticationStore>().run {
			val user = getUser(jellyfin.serverId, jellyfin.userA.id)!!
			putUser(jellyfin.serverId, jellyfin.userA.id, user.copy(accessToken = null))
		}
		koin<RequestServer>().forget(jellyfin.serverId, jellyfin.userA.id)
		assertNoSessionIsLeft()
	}

	@Test
	fun aSessionOfSomebodyElseIsNeverUsed() {
		use(jellyfin.userA)
		seerr.signInAs = RequestAccounts[1]
		assertTrue(link() is LinkResult.Failed)
		assertEquals(UnlinkedReason.IDENTITY_MISMATCH, (client.state.value as SeerrState.NotLinked).reason)
		assertTrue(client.requests.prepare(movie) is PrepareResult.Refused)
		assertEquals(emptyList<Any>(), seerr.writes)
		assertNoSessionIsLeft()
	}

	@Test
	fun anExpiredSessionAndAClosedGateAreDifferentThings() {
		use(jellyfin.userA)
		link()
		seerr.expireSessions()
		assertEquals(SubmitResult.Refused(SeerrFailure.SessionExpired), submit(confirmation()))
		assertTrue(client.state.value is SeerrState.NotLinked)

		link()
		val confirmation = confirmation()
		seerr.gateCookie = "closed"
		assertTrue((submit(confirmation) as SubmitResult.Refused).reason is SeerrFailure.Access)
		assertTrue(client.state.value is SeerrState.Unavailable)
		assertEquals(emptyList<Any>(), seerr.writes)

		seerr.gateCookie = null
		assertTrue("The session of the profile outlived the gate", connect() is SeerrState.Linked)
	}

	@Test
	fun onlyOwnRequestsCanBeTakenBack() {
		use(jellyfin.userA)
		link()
		val own = seerr.addRequest(RequestAccounts[0], "movie", 502)
		val other = seerr.addRequest(RequestAccounts[1], "movie", 503)
		assertEquals(CancelResult.NotOwned, runBlocking { client.requests.cancel(other) })
		assertEquals(CancelResult.Cancelled, runBlocking { client.requests.cancel(own) })
		assertEquals(1, seerr.requestCount(RequestAccounts[1]))
	}

	@Test
	fun withoutAnAddressThereIsNoClient() {
		deployment = deployment.copy(seerrUrl = null)
		assertNull(koin<RequestServer>().client)
	}

	@Test
	fun withoutKnowingTheServerThereIsNoClient() {
		deployment = deployment.copy(seerrServerId = null)
		assertNull(koin<RequestServer>().client)
	}

	@Test
	fun theDemoWorksWithoutAnyServer() {
		deployment = deployment.copy(seerrUrl = null, seerrServerId = null, hasDemoRequests = true)
		use(jellyfin.userA)
		val server = koin<RequestServer>()
		assertTrue(server.isDemo)
		assertFalse(runBlocking { server.isReady() })
		assertEquals("Anna", (runBlocking { client.link(client.offerLink()!!) } as LinkResult.Linked).account.displayName)
		assertTrue(runBlocking { server.isReady() })
		assertNotNull(runBlocking { client.requests.mine() })
		assertEquals(emptyList<Any>(), jellyfin.approvedCodes)
		assertEquals(emptyList<Any>(), seerr.calls)
	}

	private fun waitUntil(what: String, condition: () -> Boolean) {
		val end = System.currentTimeMillis() + 10_000
		while (!condition()) {
			check(System.currentTimeMillis() < end) { "Timed out waiting until $what" }
			idle()
			Thread.sleep(20)
		}
	}
}
