package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.test.advanceUntilIdle

private suspend fun TestTv.uncertain(draft: RequestDraft, fault: Fault): UnresolvedRequest {
	seerr.failNext("request", fault)
	return submit(draft).shouldBeInstanceOf<SubmitResult.Uncertain>().request
}

class UncertainWriteTest : FunSpec({
	test("a lost answer is never repeated and found by looking") {
		tvTest {
			linked()
			val open = uncertain(saltAndIron, Fault.LostAnswer)
			scope.advanceUntilIdle()
			posts().size shouldBe 1

			client.requests.prepare(saltAndIron).shouldBeInstanceOf<PrepareResult.Refused>().reason
				.shouldBeInstanceOf<RequestRefusal.Unresolved>()
			client.requests.refresh(open).shouldBeInstanceOf<RefreshResult.Exists>().request.title shouldBe saltAndIron.key
			posts().size shouldBe 1
		}
	}

	test("only after a look may the person be asked again") {
		tvTest {
			linked()
			val earlier = prepare(saltAndIron)
			val open = uncertain(saltAndIron, Fault.LostCall)
			// A question that was already on screen does not get around it.
			client.requests.submit(earlier).shouldBeInstanceOf<SubmitResult.Refused>().reason
				.shouldBeInstanceOf<RequestRefusal.Unresolved>()
			client.requests.refresh(open) shouldBe RefreshResult.DoesNotExist
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
			seerr.requestCount(MAYA.id) shouldBe 1
		}
	}

	test("a look that fails keeps the question open") {
		tvTest {
			linked()
			val open = uncertain(saltAndIron, Fault.LostAnswer)
			seerr.failNext("movie/501", Fault.NoConnection)
			client.requests.refresh(open).shouldBeInstanceOf<RefreshResult.Unknown>()
			client.requests.prepare(saltAndIron).shouldBeInstanceOf<PrepareResult.Refused>()
			client.requests.refresh(open).shouldBeInstanceOf<RefreshResult.Exists>()
		}
	}

	test("other titles and qualities are not held up") {
		tvTest {
			linked()
			uncertain(saltAndIron, Fault.LostCall)
			submit(nightjar).shouldBeInstanceOf<SubmitResult.Created>()
			// The series with the same number is another title.
			submit(northwind(1)).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	test("no connection at all is a clear outcome") {
		tvTest {
			linked()
			seerr.failNext("request", Fault.NoConnection)
			submit(saltAndIron) shouldBe
				SubmitResult.Refused(SeerrFailure.Access(AccessProblem.Unreachable(UnreachableReason.CONNECTION)))
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	test("a gateway error or an unreadable success leaves the outcome open") {
		for ((code, body) in listOf(504 to "<html>", 502 to "{}", 201 to "{}", 201 to """{"id":""")) {
			tvTest {
				linked()
				uncertain(saltAndIron, Fault.Answer(code, body))
			}
		}
	}

	test("somebody else's request does not pass for the own one") {
		tvTest {
			linked()
			val open = uncertain(saltAndIron, Fault.LostCall)
			seerr.addRequest(JONAS.id, "movie", 501)
			client.requests.refresh(open) shouldBe RefreshResult.DoesNotExist
		}
	}

	test("an open question of one profile cannot be settled by another") {
		tvTest {
			linked()
			val open = uncertain(saltAndIron, Fault.LostAnswer)
			profiles.value = jonas
			linked()
			client.requests.refresh(open) shouldBe RefreshResult.Unknown(SeerrFailure.ProfileChanged)
			client.requests.prepare(saltAndIron).shouldBeInstanceOf<PrepareResult.Ready>()
			profiles.value = maya
			client.connect()
			client.requests.prepare(saltAndIron).shouldBeInstanceOf<PrepareResult.Refused>()
		}
	}

	test("looking at an old question again does not settle a newer one for the same title") {
		tvTest {
			linked()
			val first = uncertain(northwind(1), Fault.LostAnswer)
			client.requests.refresh(first).shouldBeInstanceOf<RefreshResult.Exists>()
			val second = uncertain(northwind(2), Fault.LostAnswer)
			client.requests.refresh(first).shouldBeInstanceOf<RefreshResult.Exists>()
			client.requests.prepare(northwind(2)) shouldBe PrepareResult.Refused(RequestRefusal.Unresolved(second))
			client.requests.refresh(second).shouldBeInstanceOf<RefreshResult.Exists>()
			client.requests.prepare(northwind(3)).shouldBeInstanceOf<PrepareResult.Ready>()
		}
	}

	test("a request that is still on its way is not taken for one without an answer") {
		tvTest {
			linked()
			val seen = mutableListOf<PrepareResult>()
			seerr.beforeCall = { if (it.path in listOf("auth/me", "request")) seen += client.requests.prepare(saltAndIron) }
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
			seen shouldBe List(2) { PrepareResult.Refused(RequestRefusal.AlreadyRunning) }
		}
	}

	test("for a series every season counts") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "tv", 501, listOf(1))
			// Season 1 was requested before. That season 2 is still open shows that the new request never arrived.
			val lost = uncertain(northwind(1, 2), Fault.LostCall)
			client.requests.refresh(lost) shouldBe RefreshResult.DoesNotExist
			val arrived = uncertain(northwind(1, 2), Fault.LostAnswer)
			client.requests.refresh(arrived).shouldBeInstanceOf<RefreshResult.Exists>().request.seasons.map { it.number } shouldBe listOf(2)
		}
	}
})
