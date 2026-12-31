package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeCall
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.yield
import kotlin.time.Duration.Companion.minutes

private val profileChanged = LinkResult.Failed(LinkFailure.Other(SeerrFailure.ProfileChanged))

class LinkingTest : FunSpec({
	test("a confirmed profile is linked to its own account") {
		tvTest {
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().reason.shouldBeNull()
			val offer = client.offerLink().shouldNotBeNull()
			offer.profileName shouldBe "Maya"
			val account = client.link(offer).shouldBeInstanceOf<LinkResult.Linked>().account
			account.id shouldBe MAYA.id
			state.shouldBeInstanceOf<SeerrState.Linked>().account shouldBe account
			seerr.calls.map { it.method to it.path } shouldBe listOf(
				"GET" to "settings/public",
				"POST" to "auth/jellyfin/quickconnect/initiate",
				"GET" to "auth/jellyfin/quickconnect/check",
				"POST" to "auth/jellyfin/quickconnect/authenticate",
				"GET" to "auth/me",
			)
		}
	}

	test("the steps are shown in order") {
		tvTest {
			client.connect()
			val steps = mutableListOf<LinkStep>()
			seerr.beforeCall = { (state as? SeerrState.Linking)?.let { steps += it.step } }
			val ordinary = approve
			approve = { steps += (state as SeerrState.Linking).step; ordinary(it) }
			client.link(client.offerLink().shouldNotBeNull())
			steps shouldBe LinkStep.entries
		}
	}

	test("an offer is good for one attempt and one login") {
		tvTest {
			client.connect()
			val used = client.offerLink().shouldNotBeNull()
			client.link(used)
			client.link(used) shouldBe LinkResult.Failed(LinkFailure.OfferUsed)
			client.offerLink().shouldBeNull()

			profiles.value = jonas
			client.connect()
			val stale = client.offerLink().shouldNotBeNull()
			profiles.value = maya
			profiles.value = jonas
			client.connect()
			val before = seerr.calls.size
			client.link(stale) shouldBe profileChanged
			seerr.calls.size shouldBe before
		}
	}

	test("a session for another account is rejected, closed and forgotten") {
		tvTest {
			seerr.signInAs = JONAS.id
			link() shouldBe LinkResult.Failed(LinkFailure.Other(SeerrFailure.IdentityMismatch))
			state.shouldBeInstanceOf<SeerrState.NotLinked>().reason shouldBe UnlinkedReason.IDENTITY_MISMATCH
			store.entries.keys.shouldBeEmpty()
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
			events shouldContain SeerrEvent.IdentityRejected("auth/me")
		}
	}

	test("an account that does not say who it is, is rejected") {
		tvTest {
			seerr.hideJellyfinId = true
			link() shouldBe LinkResult.Failed(LinkFailure.Other(SeerrFailure.IdentityMismatch))
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
		}
	}

	test("same name and same number are no proof of identity") {
		tvTest {
			seerr.setAccount(MAYA.copy(jellyfinUserId = "b".repeat(32)))
			seerr.signInAs = MAYA.id
			link() shouldBe LinkResult.Failed(LinkFailure.Other(SeerrFailure.IdentityMismatch))
		}
	}

	// Each step is hit twice: before Seerr acts and after it has acted but before its answer is there.
	val steps = listOf("quickconnect/initiate", "quickconnect/check", "quickconnect/authenticate", "auth/me")
	for (step in steps) for (late in listOf(false, true)) {
		test("a switch during $step ${if (late) "after" else "before"} Seerr acted leaves nothing behind") {
			tvTest {
				client.connect()
				val switch: (FakeCall) -> Unit = { if (it.path.endsWith(step)) profiles.value = jonas }
				if (late) seerr.beforeAnswer = switch else seerr.beforeCall = switch
				client.link(client.offerLink().shouldNotBeNull()) shouldBe profileChanged
				state.shouldBeInstanceOf<SeerrState.NotChecked>().profile shouldBe jonas.key
				store.entries.keys.shouldBeEmpty()
				scope.advanceUntilIdle()
				// Only an answer that never arrived can leave a session open: nobody knows its cookie.
				if (step == "auth/me") seerr.openSessions.shouldBeEmpty()

				seerr.beforeCall = {}
				seerr.beforeAnswer = {}
				client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().profile shouldBe jonas.key
				seerr.calls.last().accountId.shouldBeNull()
			}
		}
	}

	test("a switch while Jellyfin approves stops before anybody signs in") {
		tvTest {
			client.connect()
			val ordinary = approve
			approve = { ordinary(it).also { profiles.value = jonas } }
			client.link(client.offerLink().shouldNotBeNull()) shouldBe profileChanged
			seerr.calls.map { it.path } shouldNotContain "auth/jellyfin/quickconnect/authenticate"
		}
	}

	test("a switch while the session is being saved does not link the next profile") {
		tvTest {
			store.beforeSave = { profiles.value = jonas }
			link() shouldBe profileChanged
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().profile shouldBe jonas.key
			store.entries.keys.map { it.profile }.shouldNotContain(jonas.key)
		}
	}

	// A store may finish its work before it notices that nobody waits for it any more.
	for (blocking in listOf(false, true)) {
		test("a session that could not be saved before a switch is ended, not lost (store ${if (blocking) "finishes" else "stops"})") {
			tvTest {
				store.beforeSave = {
					profiles.value = jonas
					if (!blocking) yield()
				}
				link() shouldBe profileChanged
				scope.advanceUntilIdle()
				seerr.openSessions.shouldBeEmpty()
				store.entries.keys.shouldBeEmpty()
				profiles.value = maya
				client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().reason.shouldBeNull()
			}
		}
	}

	test("a session no store has taken is used while the profile stays and ended when it goes") {
		tvTest {
			store.beforeSave = { withTimeout(1_000) { awaitCancellation() } }
			link().shouldBeInstanceOf<LinkResult.Linked>()
			scope.advanceUntilIdle()
			seerr.openSessions shouldBe listOf(MAYA.id)
			client.catalog.trending().shouldBeInstanceOf<SeerrResult.Success<*>>()
			profiles.value = jonas
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
		}
	}

	test("a second offer does not cost the session the first one led to") {
		tvTest {
			client.connect()
			val offers = List(3) { client.offerLink().shouldNotBeNull() }
			val account = client.link(offers[0]).shouldBeInstanceOf<LinkResult.Linked>().account
			approve = { false }
			client.link(offers[1]) shouldBe LinkResult.Linked(account)

			// The session is there but could not be proven the last time.
			approve = { seerr.approveCode(it.code.reveal(), it.profile.userId) }
			seerr.failNext("auth/me", Fault.LostCall)
			client.connect()
			val timeout = AccessProblem.Unreachable(UnreachableReason.TIMEOUT)
			client.link(offers[2]) shouldBe LinkResult.Failed(LinkFailure.Other(SeerrFailure.Access(timeout)))
			client.connect().shouldBeInstanceOf<SeerrState.Linked>()
			scope.advanceUntilIdle()
			seerr.openSessions shouldBe listOf(MAYA.id)
			store.entries.size shouldBe 1
		}
	}

	test("two offers accepted at the same moment open one session") {
		tvTest {
			client.connect()
			val results = List(2) { client.offerLink().shouldNotBeNull() }.map { scope.async { client.link(it) } }.awaitAll()
			results.forEach { it.shouldBeInstanceOf<LinkResult.Linked>().account.id shouldBe MAYA.id }
			seerr.openSessions shouldBe listOf(MAYA.id)
		}
	}

	test("signing out ends a stored session although only cookies of the CSRF protection are at hand") {
		tvTest {
			seerr.csrfProtection = true
			linked()
			profiles.value = jonas
			profiles.value = maya
			// Seerr answers, but the check stops before the stored session is read.
			seerr.mediaServerType = 1
			client.connect().shouldBeInstanceOf<SeerrState.Unavailable>()
			client.signOut(maya.key)
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
		}
	}

	test("with Seerr's CSRF protection on, everything that writes still works") {
		tvTest {
			seerr.csrfProtection = true
			// Also after an attempt that led nowhere.
			approve = { false }
			link() shouldBe LinkResult.Failed(LinkFailure.NotApproved)
			approve = { seerr.approveCode(it.code.reveal(), it.profile.userId) }
			linked()
			val id = submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>().request.id
			client.requests.cancel(id) shouldBe CancelResult.Cancelled

			profiles.value = jonas
			linked()
			profiles.value = maya
			client.connect().shouldBeInstanceOf<SeerrState.Linked>()
			submit(nightjar).shouldBeInstanceOf<SubmitResult.Created>()
			client.signOut(maya.key)
			client.signOut(jonas.key)
			scope.advanceUntilIdle()
			seerr.openSessions.shouldBeEmpty()
		}
	}

	test("the approver gets the profile the code is for, and its refusal or failure ends the attempt") {
		tvTest {
			approve = { it.profile shouldBe maya.key; false }
			link() shouldBe LinkResult.Failed(LinkFailure.NotApproved)
			state.shouldBeInstanceOf<SeerrState.NotLinked>()
			approve = { error("Jellyfin is gone") }
			link() shouldBe LinkResult.Failed(LinkFailure.NotApproved)
			approve = { awaitCancellation() }
			link() shouldBe LinkResult.Failed(LinkFailure.NotApproved)
			// The app's own timeout is a cancellation too, but not one of this attempt.
			approve = { withTimeout(1_000) { awaitCancellation() } }
			link() shouldBe LinkResult.Failed(LinkFailure.NotApproved)
			seerr.openSessions.shouldBeEmpty()
		}
	}

	test("polling gives up after two minutes") {
		tvTest {
			approve = { true }
			client.connect()
			val start = scope.currentTime
			client.link(client.offerLink().shouldNotBeNull()) shouldBe LinkResult.Failed(LinkFailure.TimedOut)
			scope.currentTime - start shouldBe 2.minutes.inWholeMilliseconds
			seerr.calls.count { it.path.endsWith("check") } shouldBe 60
		}
	}

	test("polling survives a short interruption but not a closed gate or a forgotten code") {
		tvTest {
			client.connect()
			repeat(3) { seerr.failNext("auth/jellyfin/quickconnect/check", Fault.LostCall) }
			client.link(client.offerLink().shouldNotBeNull()).shouldBeInstanceOf<LinkResult.Linked>()
		}
		tvTest {
			client.connect()
			seerr.failNext("auth/jellyfin/quickconnect/check", Fault.Answer(401, "{}"))
			client.link(client.offerLink().shouldNotBeNull()) shouldBe
				LinkResult.Failed(LinkFailure.Other(SeerrFailure.Access(AccessProblem.GateBlocked(GateAnswer.UNAUTHORIZED))))
			state.shouldBeInstanceOf<SeerrState.Unavailable>()
		}
		tvTest {
			client.connect()
			seerr.failNext("auth/jellyfin/quickconnect/check", Fault.Answer(404, """{"message":"gone"}"""))
			client.link(client.offerLink().shouldNotBeNull()) shouldBe LinkResult.Failed(LinkFailure.TimedOut)
		}
	}

	test("a secret in an unexpected form is not used") {
		tvTest {
			client.connect()
			seerr.failNext("auth/jellyfin/quickconnect/initiate", Fault.Answer(200, """{"code":"123456","secret":"../../settings"}"""))
			client.link(client.offerLink().shouldNotBeNull()) shouldBe LinkResult.Failed(LinkFailure.Other(SeerrFailure.UnexpectedAnswer))
		}
	}

	test("a Jellyfin user unknown to Seerr is told so") {
		tvTest(first = maya.copy(userId = "c".repeat(32))) {
			seerr.newAccountsAllowed = false
			link() shouldBe LinkResult.Failed(LinkFailure.AccountNotAllowed)
			seerr.newAccountsAllowed = true
			link().shouldBeInstanceOf<LinkResult.Linked>()
		}
	}

	test("cancelling the caller stops the attempt and offers a new one") {
		tvTest {
			approve = { true }
			client.connect()
			val offer = client.offerLink().shouldNotBeNull()
			val attempt = scope.launch { client.link(offer) }
			scope.runCurrent()
			state.shouldBeInstanceOf<SeerrState.Linking>()
			attempt.cancel()
			scope.runCurrent()
			state.shouldBeInstanceOf<SeerrState.NotLinked>()
			val calls = seerr.calls.size
			scope.advanceUntilIdle()
			seerr.calls.size shouldBe calls
			client.offerLink().shouldNotBeNull()
		}
	}

	test("signing out while linking ends the attempt and stores nothing") {
		tvTest {
			approve = { true }
			client.connect()
			val offer = client.offerLink().shouldNotBeNull()
			val attempt = scope.async { client.link(offer) }
			scope.runCurrent()
			client.signOut(maya.key)
			attempt.await() shouldBe profileChanged
			store.entries.keys.shouldBeEmpty()
		}
	}
})
