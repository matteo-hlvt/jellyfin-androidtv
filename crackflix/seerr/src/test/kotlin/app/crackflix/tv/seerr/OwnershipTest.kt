package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll

/** Whose request it is: checked after sending one and before taking one back. */
class OwnershipTest : FunSpec({
	test("a request recorded for somebody else is a fault, not a success") {
		tvTest {
			linked()
			seerr.recordRequestsAs = JONAS.id
			val result = submit(saltAndIron).shouldBeInstanceOf<SubmitResult.WrongOwner>()
			events shouldContain SeerrEvent.OwnershipViolation(result.requestId)
			state.shouldBeInstanceOf<SeerrState.NotLinked>().reason shouldBe UnlinkedReason.IDENTITY_MISMATCH
			posts().size shouldBe 1
		}
	}

	test("an answer without an owner is looked up") {
		tvTest {
			linked()
			seerr.hideOwner = true
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()

			// A manager may read all requests, so the lookup can reveal the wrong owner.
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_MANAGE_REQUESTS))
			seerr.recordRequestsAs = JONAS.id
			submit(nightjar).shouldBeInstanceOf<SubmitResult.WrongOwner>()
		}
	}

	test("an owner that cannot be found out leaves the outcome open") {
		tvTest {
			linked()
			seerr.hideOwner = true
			val confirmation = prepare(saltAndIron)
			seerr.beforeAnswer = { if (it.method == "POST") seerr.failNext("request/", Fault.LostCall) }
			client.requests.submit(confirmation).shouldBeInstanceOf<SubmitResult.Uncertain>()
		}
	}

	test("one's own pending request can be taken back, and nothing else") {
		tvTest {
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_ADMIN))
			linked()
			val own = seerr.addRequest(MAYA.id, "movie", 501)
			val approved = seerr.addRequest(MAYA.id, "movie", 502).also(seerr::approve)
			val foreign = seerr.addRequest(JONAS.id, "movie", 503)
			client.requests.cancel(own) shouldBe CancelResult.Cancelled
			client.requests.cancel(own) shouldBe CancelResult.NotFound
			client.requests.cancel(approved) shouldBe CancelResult.NotPending
			// Maya is an administrator: Seerr would let her.
			client.requests.cancel(foreign) shouldBe CancelResult.NotOwned
			seerr.writes.map { it.path } shouldBe listOf("request/$own")
		}
	}

	test("taking back is checked like a request") {
		tvTest {
			linked()
			val foreign = seerr.addRequest(JONAS.id, "movie", 503)
			client.requests.cancel(foreign) shouldBe CancelResult.NotOwned
			val own = seerr.addRequest(MAYA.id, "movie", 501)

			seerr.failNext("request/$own", Fault.LostCall)
			client.requests.cancel(own).shouldBeInstanceOf<CancelResult.Failed>()
			val twice = List(2) { scope.async { client.requests.cancel(own) } }
			twice.awaitAll() shouldContainExactlyInAnyOrder listOf(CancelResult.Cancelled, CancelResult.AlreadyRunning)

			val next = seerr.addRequest(MAYA.id, "movie", 501)
			seerr.beforeCall = { if (it.method == "GET" && it.path == "request/$next") profiles.value = jonas }
			client.requests.cancel(next) shouldBe CancelResult.Failed(SeerrFailure.ProfileChanged)
			seerr.beforeCall = {}
			linked()
			client.requests.cancel(next) shouldBe CancelResult.NotOwned
			seerr.writes.size shouldBe 1
		}
	}
})
