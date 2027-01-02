package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeSeerr
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.seerr.fake.GateStyle
import app.crackflix.tv.seerr.http.RawResponse
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.http.classify
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.withTimeout

class AccessTest : FunSpec({
	test("only a plain https address is an origin") {
		SeerrOrigin.parse("https://seerr.example.com/").shouldNotBeNull().value shouldBe "https://seerr.example.com"
		SeerrOrigin.parse(" https://Seerr.example.com:8443 ").shouldNotBeNull().value shouldBe "https://seerr.example.com:8443"
		listOf(
			"http://seerr.example.com", "http://localhost:5055", "seerr.example.com", "", "ftp://seerr.example.com",
			"https://user:pass@seerr.example.com", "https://seerr.example.com/login",
			"https://seerr.example.com/?a=b", "https://seerr.example.com/#x",
		).forEach { SeerrOrigin.parse(it).shouldBeNull() }
		SeerrOrigin.forLoopback("http://seerr.example.com").shouldBeNull()
	}

	fun problemOf(code: Int, body: String, type: String = "application/json", location: String? = null) =
		classify(RawResponse(code, type, location, body), ORIGIN).shouldBeInstanceOf<Reply.NoAnswer>().problem

	test("answers of the gate, of Seerr and of strangers are told apart") {
		val page = "<!DOCTYPE html><html></html>"
		problemOf(401, "{}") shouldBe AccessProblem.GateBlocked(GateAnswer.UNAUTHORIZED)
		problemOf(401, "") shouldBe AccessProblem.GateBlocked(GateAnswer.UNAUTHORIZED)
		problemOf(403, page, "text/html") shouldBe AccessProblem.GateBlocked(GateAnswer.SIGN_IN_PAGE)
		problemOf(200, page, "text/html; charset=utf-8") shouldBe AccessProblem.GateBlocked(GateAnswer.SIGN_IN_PAGE)
		problemOf(200, page) shouldBe AccessProblem.GateBlocked(GateAnswer.SIGN_IN_PAGE)
		problemOf(302, "", location = "https://login.example.com/realms/home") shouldBe AccessProblem.GateBlocked(GateAnswer.REDIRECT)
		problemOf(302, "", location = "/oauth2/start?rd=%2F") shouldBe AccessProblem.GateBlocked(GateAnswer.REDIRECT)
		problemOf(302, "", location = "http://seerr.example.com/api") shouldBe AccessProblem.GateBlocked(GateAnswer.REDIRECT)
		problemOf(302, "", location = "/somewhere") shouldBe AccessProblem.NotSeerr
		problemOf(302, "") shouldBe AccessProblem.NotSeerr
		problemOf(404, page, "text/html") shouldBe AccessProblem.NotSeerr
		problemOf(200, "OK", "text/plain") shouldBe AccessProblem.NotSeerr
		problemOf(502, page, "text/html") shouldBe AccessProblem.Down(502)
		problemOf(504, """{"message":"timeout"}""") shouldBe AccessProblem.Down(504)
		problemOf(500, "") shouldBe AccessProblem.Down(500)
	}

	test("Seerr's own refusals are not mistaken for the gate") {
		classify(RawResponse(403, "application/json", null, """{"status":403,"error":"No"}"""), ORIGIN).shouldBeInstanceOf<Reply.Answer>()
		classify(RawResponse(401, "application/json", null, """{"message":"No"}"""), ORIGIN).shouldBeInstanceOf<Reply.Answer>()
		classify(RawResponse(500, "application/json", null, """{"message":"No"}"""), ORIGIN).shouldBeInstanceOf<Reply.Answer>()
		classify(RawResponse(204, null, null, ""), ORIGIN).shouldBeInstanceOf<Reply.Answer>()
	}

	GateStyle.entries.forEach { style ->
		test("a gate without credentials makes requests unavailable: $style") {
			tvTest {
				seerr.gateCookie = "open-sesame"
				seerr.gateStyle = style
				client.connect().shouldBeInstanceOf<SeerrState.Unavailable>().problem.shouldBeInstanceOf<AccessProblem.GateBlocked>()
				client.offerLink().shouldBeNull()
				client.catalog.trending().shouldBeInstanceOf<SeerrResult.Failure>().failure.shouldBeInstanceOf<SeerrFailure.Access>()
				seerr.calls.map { it.path } shouldBe listOf("settings/public")
			}
		}
	}

	test("gate credentials are asked for per profile and get through") {
		val asked = mutableListOf<ProfileKey>()
		val gate = GateCredentialSource { profile ->
			asked += profile
			if (profile == maya.key) GateCredential.Cookie(FakeSeerr.GATE_COOKIE, Secret("open-sesame")) else null
		}
		tvTest(gate = gate) {
			seerr.gateCookie = "open-sesame"
			linked()
			profiles.value = jonas
			client.connect().shouldBeInstanceOf<SeerrState.Unavailable>()
			asked.toSet() shouldBe setOf(maya.key, jonas.key)
			seerr.calls.last().cookies.shouldBe(emptyMap())
		}
	}

	test("a bearer token gets through as well, and a failing source counts as none") {
		tvTest(gate = { GateCredential.Bearer(Secret("open-sesame")) }) {
			seerr.gateCookie = "open-sesame"
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>()
		}
		listOf<GateCredentialSource>(
			GateCredentialSource { error("broken") },
			GateCredentialSource { withTimeout(1_000) { awaitCancellation() } },
			GateCredentialSource { GateCredential.Bearer(Secret("line\nbreak")) },
		).forEach { broken ->
			tvTest(gate = broken) {
				seerr.gateCookie = "open-sesame"
				client.connect().shouldBeInstanceOf<SeerrState.Unavailable>()
			}
		}
	}

	test("offline, down, foreign and unfinished servers are told apart") {
		suspend fun TestTv.problem() = client.connect().shouldBeInstanceOf<SeerrState.Unavailable>().problem
		tvTest {
			seerr.failNext("settings", Fault.NoConnection)
			problem() shouldBe AccessProblem.Unreachable(UnreachableReason.CONNECTION)
			seerr.failNext("settings", Fault.LostCall)
			problem() shouldBe AccessProblem.Unreachable(UnreachableReason.TIMEOUT)
			seerr.failNext("settings", Fault.Answer(500, """{"message":"x"}"""))
			problem() shouldBe AccessProblem.Down(500)
			seerr.failNext("settings", Fault.Answer(200, """{"name":"something else"}"""))
			problem() shouldBe AccessProblem.NotSeerr
			seerr.failNext("settings", Fault.Answer(200, """{"initialized":false,"applicationTitle":"Seerr"}"""))
			problem() shouldBe AccessProblem.NotSetUp
			seerr.mediaServerType = 1
			problem() shouldBe AccessProblem.NotJellyfin
			seerr.mediaServerType = 2
			seerr.down = 503
			problem() shouldBe AccessProblem.Down(503)
			seerr.down = null
			client.connect().shouldBeInstanceOf<SeerrState.NotLinked>().settings.partialRequestsEnabled shouldBe true
		}
	}

	test("a profile of another Jellyfin server never reaches this Seerr") {
		tvTest(first = maya.copy(serverId = "8".repeat(32))) {
			state.shouldBeInstanceOf<SeerrState.OtherServer>()
			client.connect().shouldBeInstanceOf<SeerrState.OtherServer>()
			client.offerLink().shouldBeNull()
			client.catalog.trending() shouldBe SeerrResult.Failure(SeerrFailure.NotLinked)
			seerr.calls.shouldBeEmpty()
		}
	}

	test("nobody, and a profile that is not ready, get no state of their own") {
		tvTest(first = null) {
			client.connect() shouldBe SeerrState.NoProfile
			profiles.value = maya.copy(ready = false)
			client.connect() shouldBe SeerrState.NoProfile
			profiles.value = maya.copy(userId = "not-an-id")
			client.connect() shouldBe SeerrState.NoProfile
			client.catalog.trending() shouldBe SeerrResult.Failure(SeerrFailure.ProfileChanged)
			seerr.calls.shouldBeEmpty()
		}
	}
})
