package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.withTimeout

/** A source that has to fetch its credential first. All a call does before it leaves happens while this takes its time. */
private class SlowGate : GateCredentialSource {
	var onNextCall: (suspend () -> Unit)? = null

	override suspend fun credentialFor(profile: ProfileKey): GateCredential? {
		onNextCall.also { onNextCall = null }?.invoke()
		return null
	}
}

private class Held<T>(val result: Deferred<T>, val release: CompletableDeferred<Unit>)

/** Runs [block] until the call after the one to [path], and keeps that call from leaving. */
private fun <T> TestTv.holdAfter(path: String, gate: SlowGate, block: suspend () -> T): Held<T> {
	val release = CompletableDeferred<Unit>()
	seerr.beforeAnswer = { call ->
		if (call.path == path) {
			seerr.beforeAnswer = {}
			gate.onNextCall = release::await
		}
	}
	val result = scope.async { block() }
	scope.runCurrent()
	result.isCompleted shouldBe false
	return Held(result, release)
}

private fun slowGateTest(block: suspend TestTv.(SlowGate) -> Unit) {
	val gate = SlowGate()
	tvTest(gate = gate) { block(gate) }
}

/** More than a request takes. */
private val STEPS = 1..40

/** Lets [action] happen when the client has planned its next [step] steps. */
private fun TestTv.interrupt(step: Int, action: () -> Unit) {
	var left = step
	dispatcher.onStep = {
		if (--left == 0) {
			dispatcher.onStep = {}
			action()
		}
	}
}

/** Everything was checked, and then the call has to wait. What changes in that time must still count. */
class LastMomentTest : FunSpec({
	test("a switch while a request waits to leave stops it") {
		slowGateTest { gate ->
			linked()
			val confirmation = prepare(saltAndIron)
			val held = holdAfter("auth/me", gate) { client.requests.submit(confirmation) }
			profiles.value = jonas
			held.release.complete(Unit)
			held.result.await() shouldBe SubmitResult.Refused(RequestRefusal.ConfirmationVoid)
			scope.advanceUntilIdle()
			posts().shouldBeEmpty()
			// It never left, so there is nothing to look up.
			profiles.value = maya
			client.connect()
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	test("a request waits while the app looks at its session, and goes out if that stays") {
		slowGateTest { gate ->
			linked()
			val before = state
			val own = seerr.addRequest(MAYA.id, "movie", 502)
			val confirmation = prepare(saltAndIron)
			val held = holdAfter("auth/me", gate) { client.requests.submit(confirmation) }
			profiles.value = maya.copy(isSettled = false)
			held.release.complete(Unit)
			val removal = scope.async { client.requests.cancel(own) }
			scope.advanceUntilIdle()
			seerr.writes.shouldBeEmpty()

			profiles.value = maya
			held.result.await().shouldBeInstanceOf<SubmitResult.Created>()
			removal.await() shouldBe CancelResult.Cancelled
			state shouldBe before
		}
	}

	test("a request that waits for the session is not sent when that ends") {
		tvTest {
			linked()
			for (next in listOf(null, jonas, maya.copy(loginId = 2))) {
				profiles.value = maya
				client.connect()
				val confirmation = prepare(saltAndIron)
				profiles.value = maya.copy(isSettled = false)
				val result = scope.async { client.requests.submit(confirmation) }
				scope.advanceUntilIdle()
				result.isCompleted shouldBe false
				profiles.value = next
				result.await() shouldBe SubmitResult.Refused(RequestRefusal.ConfirmationVoid)
			}
			posts().shouldBeEmpty()
		}
	}

	test("a switch that nobody has been told about yet stops it as well") {
		slowGateTest { gate ->
			linked()
			val confirmation = prepare(saltAndIron)
			val own = seerr.addRequest(MAYA.id, "movie", 502)
			val request = holdAfter("auth/me", gate) { client.requests.submit(confirmation) }
			// Inside a coroutine that was started without a dispatch, others of that kind have to wait. So does the one
			// that follows the profile.
			scope.launch(Dispatchers.Unconfined) {
				profiles.value = jonas
				request.release.complete(Unit)
				scope.runCurrent()
			}
			request.result.await() shouldBe SubmitResult.Refused(RequestRefusal.ConfirmationVoid)

			profiles.value = maya
			client.connect()
			val removal = holdAfter("request/$own", gate) { client.requests.cancel(own) }
			scope.launch(Dispatchers.Unconfined) {
				profiles.value = jonas
				removal.release.complete(Unit)
				scope.runCurrent()
			}
			removal.result.await() shouldBe CancelResult.Failed(SeerrFailure.ProfileChanged)
			seerr.writes.shouldBeEmpty()
		}
	}

	for (person in listOf(JONAS, MAYA)) test("nothing leaves with a new session before it is proven, here one of ${person.name}") {
		slowGateTest { gate ->
			linked()
			val own = seerr.addRequest(MAYA.id, "movie", 502)
			val writes = listOf<Pair<String, suspend () -> Any>>(
				"auth/me" to prepare(saltAndIron).let { suspend { client.requests.submit(it) } },
				"request/$own" to suspend { client.requests.cancel(own) },
			)
			for ((path, write) in writes) {
				val held = holdAfter(path, gate) { write() }
				// Meanwhile the session ends, somebody links again, and the new session is not checked yet.
				seerr.expireSessions()
				client.catalog.trending() shouldBe SeerrResult.Failure(SeerrFailure.SessionExpired)
				seerr.signInAs = person.id
				seerr.beforeCall = { if (it.path == "auth/me") held.release.complete(Unit) }
				link()
				held.result.await()
				seerr.beforeCall = {}
				seerr.signInAs = null
				if (state !is SeerrState.Linked) linked()
			}
			scope.advanceUntilIdle()
			seerr.writes.shouldBeEmpty()
		}
	}

	test("a read does not leave with a session nobody has proven either") {
		slowGateTest { gate ->
			linked()
			val held = CompletableDeferred<Unit>()
			gate.onNextCall = held::await
			val read = scope.async { client.catalog.movies() }
			scope.runCurrent()
			seerr.expireSessions()
			client.catalog.trending()
			seerr.signInAs = JONAS.id
			seerr.beforeCall = { if (it.path == "auth/me") held.complete(Unit) }
			link()
			read.await().shouldBeInstanceOf<SeerrResult.Failure>()
			seerr.calls.map { it.path to it.accountId } shouldNotContain ("discover/movies" to JONAS.id)
		}
	}

	test("a caller that goes away before the request has left takes it along") {
		slowGateTest { gate ->
			linked()
			val confirmation = prepare(saltAndIron)
			val held = holdAfter("auth/me", gate) { client.requests.submit(confirmation) }
			held.result.cancel()
			held.release.complete(Unit)
			scope.advanceUntilIdle()
			posts().shouldBeEmpty()
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	test("whenever the caller goes away, the title is requested at most once and can be asked for again") {
		for (step in STEPS) tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			lateinit var press: Job
			interrupt(step) { press.cancel() }
			press = scope.launch { client.requests.submit(confirmation) }
			scope.advanceUntilIdle()
			withClue("step $step") {
				val again = client.requests.prepare(saltAndIron).shouldBeInstanceOf<PrepareResult.Ready>().confirmation
				if (posts().isEmpty()) {
					client.requests.submit(again).shouldBeInstanceOf<SubmitResult.Created>()
				} else {
					client.requests.submit(again) shouldBe SubmitResult.Refused(RequestRefusal.AlreadyRequested)
				}
				seerr.requestCount(MAYA.id) shouldBe 1
			}
		}
	}

	for (isTold in listOf(true, false)) {
		test("whenever the profile changes, nothing leaves for the one that is gone (told: $isTold)") {
			for (step in STEPS) tvTest {
				linked()
				val confirmation = prepare(saltAndIron)
				seerr.clearRecords()
				val active = mutableSetOf<String?>()
				seerr.beforeCall = { active += profiles.value?.name }
				interrupt(step) {
					if (isTold) {
						profiles.value = jonas
					} else {
						scope.launch(Dispatchers.Unconfined) {
							profiles.value = jonas
							scope.advanceUntilIdle()
						}
					}
				}
				val result = client.requests.submit(confirmation)
				scope.advanceUntilIdle()
				withClue("step $step: $result") {
					active - "Maya" shouldBe emptySet()
					seerr.calls.map { it.accountId }.toSet() - MAYA.id shouldBe emptySet()
					posts().size shouldBe if (result is SubmitResult.Refused) 0 else 1
				}
			}
		}
	}

	test("whenever the profile changes while it is being linked, a session is either kept for it or ended") {
		for (step in STEPS) tvTest {
			client.connect()
			val offer = client.offerLink().shouldNotBeNull()
			interrupt(step) { profiles.value = jonas }
			val result = client.link(offer)
			scope.advanceUntilIdle()
			// Where the link needed fewer steps, the change comes now.
			dispatcher.onStep = {}
			profiles.value = jonas
			scope.advanceUntilIdle()
			withClue("step $step: $result") {
				store.entries.keys.map { it.profile } - maya.key shouldBe emptyList()
				seerr.openSessions shouldBe store.entries.keys.map { MAYA.id }
				client.connect().shouldBeInstanceOf<SeerrState.NotLinked>()
				profiles.value = maya
				(client.connect() is SeerrState.Linked) shouldBe store.entries.isNotEmpty()
			}
		}
	}

	test("whenever the caller of a link goes away, the state says whether there is a session") {
		for (step in STEPS) tvTest {
			client.connect()
			val offer = client.offerLink().shouldNotBeNull()
			lateinit var attempt: Job
			interrupt(step) { attempt.cancel() }
			attempt = scope.launch { client.link(offer) }
			scope.advanceUntilIdle()
			withClue("step $step: $state") {
				seerr.openSessions shouldBe if (state is SeerrState.Linked) listOf(MAYA.id) else emptyList()
				if (state !is SeerrState.Linked) link().shouldBeInstanceOf<LinkResult.Linked>()
			}
		}
	}

	test("a source that never answers holds up nobody for good") {
		slowGateTest { gate ->
			gate.onNextCall = { awaitCancellation() }
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>()
		}
	}

	test("a source that gives up before the request has left does not make it look sent") {
		slowGateTest { gate ->
			linked()
			val confirmation = prepare(saltAndIron)
			seerr.beforeAnswer = { call ->
				if (call.path == "auth/me") gate.onNextCall = { withTimeout(1_000) { awaitCancellation() } }
			}
			// Without a credential the call goes out all the same, and this gate is open.
			client.requests.submit(confirmation).shouldBeInstanceOf<SubmitResult.Created>()
			posts().map { it.accountId } shouldBe listOf(MAYA.id)
		}
	}
})
