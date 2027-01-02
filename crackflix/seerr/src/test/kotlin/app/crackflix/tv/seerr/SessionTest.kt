package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeout

private val TestTv.generation get() = (state as SeerrState.ForProfile).generation

private suspend fun TestTv.trending() = client.catalog.trending()

class SessionTest : FunSpec({
	test("a stored session is used again after Seerr confirmed whose it is") {
		runTest {
			val first = TestTv(this).linked()
			first.client.close()
			first.seerr.clearRecords()

			val second = TestTv(this, seerr = first.seerr, store = first.store)
			second.client.connect().shouldBeInstanceOf<SeerrState.Linked>().account.id shouldBe MAYA.id
			second.seerr.calls.map { it.path } shouldBe listOf("settings/public", "auth/me")
			second.client.close()
		}
	}

	test("each profile comes back to its own session") {
		tvTest {
			linked()
			profiles.value = jonas
			linked()
			for ((profile, account) in listOf(maya to MAYA, jonas to JONAS, maya to MAYA)) {
				profiles.value = profile
				client.connect().shouldBeInstanceOf<SeerrState.Linked>().account.id shouldBe account.id
				trending().shouldBeInstanceOf<SeerrResult.Success<*>>()
				seerr.calls.last().accountId shouldBe account.id
			}
		}
	}

	test("a stale cookie of one profile presented for another is destroyed without a single other call") {
		tvTest {
			linked()
			val cookies = store.entries.values.single().reveal()
			// The worst a broken store can do: Maya's cookie under a label that says Jonas.
			store.entries[SessionKey(jonas.key, ORIGIN)] = Secret(cookies.replace(maya.key.userId, jonas.key.userId))
			profiles.value = jonas
			seerr.clearRecords()

			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().reason shouldBe UnlinkedReason.IDENTITY_MISMATCH
			seerr.calls.map { it.path } shouldBe listOf("settings/public", "auth/me")
			trending() shouldBe SeerrResult.Failure(SeerrFailure.IdentityMismatch)
			seerr.calls.size shouldBe 2
			store.entries.keys.map { it.profile } shouldContainExactly listOf(maya.key)
			// Maya's session itself is hers and stays.
			seerr.openSessions shouldBe listOf(MAYA.id)
		}
	}

	test("a stored session with the wrong label or in a wrong form is never sent") {
		tvTest {
			linked()
			val entry = store.entries.values.single()
			profiles.value = jonas
			for (broken in listOf(entry, Secret("not json"), Secret("{}"), Secret(""))) {
				store.entries[SessionKey(jonas.key, ORIGIN)] = broken
				seerr.clearRecords()
				client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().reason.shouldBeNull()
				seerr.calls.map { it.path to it.cookies } shouldBe listOf("settings/public" to emptyMap())
			}
		}
	}

	test("a store that fails costs only the comfort of staying linked") {
		runTest {
			val broken = object : SessionStore {
				override suspend fun load(key: SessionKey): Secret? = error("keystore")
				override suspend fun save(key: SessionKey, session: Secret) = error("keystore")
				override suspend fun remove(key: SessionKey) = withTimeout(1_000) { awaitCancellation() }
			}
			val tv = TestTv(this)
			val client = SeerrClient(
				SeerrConfig(ORIGIN, JELLYFIN, demoServer = tv.seerr), tv.profiles, broken, { tv.approve(it) },
				dispatcher = StandardTestDispatcher(testScheduler),
			)
			client.connect()
			client.link(checkNotNull(client.offerLink())).shouldBeInstanceOf<LinkResult.Linked>()
			client.signOut(maya.key)
			client.close()
			tv.client.close()
		}
	}

	test("a session is ended on the server later when that does not answer at once") {
		tvTest {
			linked()
			repeat(2) { seerr.failNext("auth/logout", Fault.NoConnection) }
			client.signOut(maya.key)
			scope.runCurrent()
			seerr.openSessions shouldBe listOf(MAYA.id)
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
			store.entries.keys.shouldBeEmpty()
		}
	}

	test("gate expired, Seerr session expired and permission denied are three different things") {
		tvTest {
			linked()
			seerr.gateCookie = "open-sesame"
			trending() shouldBe SeerrResult.Failure(SeerrFailure.Access(AccessProblem.GateBlocked(GateAnswer.UNAUTHORIZED)))
			state.shouldBeInstanceOf<SeerrState.Unavailable>()
			// Seerr's own session survives a closed gate.
			seerr.gateCookie = null
			client.connect().shouldBeInstanceOf<SeerrState.Linked>()

			seerr.failNext("discover", Fault.Answer(403, """{"status":403,"error":"You do not have permission"}"""))
			trending() shouldBe SeerrResult.Failure(SeerrFailure.PermissionDenied)
			state.shouldBeInstanceOf<SeerrState.Linked>()

			seerr.expireSessions()
			trending() shouldBe SeerrResult.Failure(SeerrFailure.SessionExpired)
			state.shouldBeInstanceOf<SeerrState.NotLinked>().reason shouldBe UnlinkedReason.SESSION_EXPIRED
			store.entries.keys.shouldBeEmpty()
			val calls = seerr.calls.size
			trending() shouldBe SeerrResult.Failure(SeerrFailure.SessionExpired)
			seerr.calls.size shouldBe calls
			link().shouldBeInstanceOf<LinkResult.Linked>()
		}
	}

	test("a stored session that ran out asks for linking again") {
		tvTest {
			linked()
			profiles.value = null
			seerr.expireSessions()
			profiles.value = maya
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().reason shouldBe UnlinkedReason.SESSION_EXPIRED
		}
	}

	test("a short interruption does not end the session") {
		tvTest {
			linked()
			seerr.failNext("discover", Fault.NoConnection)
			trending() shouldBe SeerrResult.Failure(SeerrFailure.Access(AccessProblem.Unreachable(UnreachableReason.CONNECTION)))
			trending().shouldBeInstanceOf<SeerrResult.Success<*>>()
			seerr.failNext("auth/me", Fault.LostCall)
			client.connect().shouldBeInstanceOf<SeerrState.Unavailable>()
			client.connect().shouldBeInstanceOf<SeerrState.Linked>()
		}
	}

	test("the generation grows with every change, sign-out and new sign-in") {
		tvTest {
			var last = generation
			suspend fun grows(change: suspend () -> Unit) {
				change()
				val now = generation
				now shouldBeGreaterThan last
				last = now
			}
			grows { profiles.value = jonas }
			grows { profiles.value = maya }
			grows { profiles.value = null; profiles.value = maya }
			grows { profiles.value = maya.copy(ready = false); profiles.value = maya }
			grows { profiles.value = maya.copy(loginId = 2) }
			grows { client.signOut(maya.key) }
		}
	}

	test("signing out ends the session here, in the store and on the server") {
		tvTest {
			linked()
			client.signOut(maya.key)
			state.shouldBeInstanceOf<SeerrState.NotChecked>()
			store.entries.keys.shouldBeEmpty()
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>()
		}
	}

	test("signing out a profile that is not active leaves the active one alone") {
		tvTest {
			linked()
			profiles.value = jonas
			linked()
			val before = generation
			client.signOut(maya.key)
			scope.advanceUntilIdle()
			generation shouldBe before
			seerr.openSessions shouldBe listOf(JONAS.id)
			store.entries.keys.map { it.profile } shouldContainExactly listOf(jonas.key)
			trending().shouldBeInstanceOf<SeerrResult.Success<*>>()
		}
	}

	test("a switch keeps the stored session of the previous profile") {
		tvTest {
			linked()
			profiles.value = jonas
			store.entries.keys.map { it.profile } shouldContainExactly listOf(maya.key)
			seerr.openSessions shouldBe listOf(MAYA.id)
		}
	}

	test("an answer that arrives after a switch is discarded") {
		tvTest {
			linked()
			seerr.beforeAnswer = { if (it.path.startsWith("discover")) profiles.value = jonas }
			trending() shouldBe SeerrResult.Failure(SeerrFailure.ProfileChanged)
			seerr.calls.last().accountId shouldBe MAYA.id
			state.shouldBeInstanceOf<SeerrState.NotChecked>().profile shouldBe jonas.key
		}
	}

	test("a late refusal for the previous profile does not touch the session of the next one") {
		tvTest {
			linked()
			profiles.value = jonas
			linked()
			profiles.value = maya
			client.connect()
			seerr.beforeAnswer = { if (it.path.startsWith("discover")) profiles.value = jonas }
			seerr.failNext("discover", Fault.LostAnswer)
			trending() shouldBe SeerrResult.Failure(SeerrFailure.ProfileChanged)
			seerr.beforeAnswer = {}
			client.connect().shouldBeInstanceOf<SeerrState.Linked>().account.id shouldBe JONAS.id
		}
	}

	test("a switch is noticed even before the notification about it") {
		tvTest {
			linked()
			val calls = seerr.calls.size
			val read = scope.async { trending() }
			profiles.value = jonas
			read.await() shouldBe SeerrResult.Failure(SeerrFailure.NotLinked)
			seerr.calls.size shouldBe calls
		}
	}

	test("states of the previous profile are never published after a switch") {
		tvTest {
			linked()
			val seen = mutableListOf<SeerrState>()
			val watching = scope.launch(Dispatchers.Unconfined) { client.state.collect { seen += it } }
			seerr.beforeAnswer = { if (it.path == "auth/me") { seen.clear(); profiles.value = jonas } }
			client.connect()
			seen.filterIsInstance<SeerrState.ForProfile>().map { it.profile }.toSet() shouldBe setOf(jonas.key)
			watching.cancel()
		}
	}

	test("giving up a check leaves no state behind that says it is still going on") {
		tvTest {
			val check = scope.launch { client.connect() }
			seerr.beforeCall = { check.cancel() }
			scope.advanceUntilIdle()
			state.shouldBeInstanceOf<SeerrState.NotChecked>()
		}
	}

	test("two people with one Seerr and new permissions: the account is as fresh as the last check") {
		tvTest {
			linked()
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_ADMIN))
			client.connect().shouldBeInstanceOf<SeerrState.Linked>().account.permissions.has(Permission.MANAGE_REQUESTS) shouldBe true
		}
	}

	test("after closing nothing works any more") {
		tvTest {
			linked()
			client.close()
			state shouldBe SeerrState.NoProfile
			val calls = seerr.calls.size
			trending() shouldBe SeerrResult.Failure(SeerrFailure.ProfileChanged)
			profiles.value = jonas
			client.connect() shouldBe SeerrState.NoProfile
			seerr.calls.size shouldBe calls
			store.entries.size shouldNotBe 0
		}
	}

	test("work of the app that is given up is not mistaken for work that failed") {
		tvTest {
			var wentOn = false
			val work = scope.launch {
				appCode<Unit> { awaitCancellation() }
				wentOn = true
			}
			scope.runCurrent()
			work.cancel()
			scope.runCurrent()
			wentOn shouldBe false
			appCode<Unit> { withTimeout(1_000) { awaitCancellation() } }.shouldBeNull()
		}
	}

	test("ids match whatever their spelling, and only if they are ids") {
		val id = FakeSeerr.MAYA.jellyfinUserId
		normaliseUserId(maya.userId) shouldBe id
		normaliseUserId(" ${maya.userId.lowercase()} ") shouldBe id
		listOf(null, "", "Maya", "0".repeat(32), "00000000-0000-0000-0000-000000000000", "a".repeat(31), "g".repeat(32))
			.forEach { normaliseUserId(it).shouldBeNull() }
	}
})
