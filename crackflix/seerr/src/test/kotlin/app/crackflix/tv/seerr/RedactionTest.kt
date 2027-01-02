package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.SessionCookies
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf

class RedactionTest : FunSpec({
	val hidden = "hunter2hunter2"

	test("types that carry secrets do not show them") {
		val secret = Secret(hidden)
		val cookies = SessionCookies(ORIGIN).apply { restore(listOf("connect.sid=$hidden; path=/")) }
		cookies.hasSession shouldBe true
		listOf(
			secret,
			listOf(secret),
			GateCredential.Bearer(secret),
			GateCredential.Cookie("_gate", secret),
			ApprovalRequest(maya.key, secret),
			cookies,
			ApiCall(Method.GET, listOf("auth", "check"), listOf("secret" to hidden)),
		).forEach { it.toString() shouldNotContain hidden }
	}

	test("nothing that leaves the library while linking and requesting contains a code, a secret or a cookie") {
		tvTest {
			val secrets = mutableSetOf<String>()
			val shown = mutableListOf<Any?>()
			seerr.beforeCall = { call ->
				secrets += call.cookies.values
				call.query["secret"]?.let(secrets::add)
				shown.add(state)
			}
			val ordinary = approve
			approve = { secrets += it.code.reveal(); shown.add(it); ordinary(it) }
			seerr.failNext("auth/jellyfin/quickconnect/check", Fault.LostCall)
			shown.add(link())
			shown.add(prepare(saltAndIron))
			seerr.failNext("request", Fault.LostAnswer)
			shown.add(submit(saltAndIron))
			shown.add(client.requests.mine())
			shown.add(events)
			shown.add(store.entries)
			secrets.shouldNotBeEmpty()
			secrets.size shouldBe 3
			for (value in shown) for (secret in secrets) value.toString() shouldNotContain secret
		}
	}

	test("events name routes without numbers") {
		tvTest {
			linked()
			client.catalog.movie(501)
			val call = events.last().shouldBeInstanceOf<SeerrEvent.Call>()
			call.took.shouldNotBeNull()
			call.copy(took = null) shouldBe SeerrEvent.Call("GET", "movie/{id}", "Answer(200)", took = null)
		}
	}

	test("messages of other services are shown only when harmless") {
		safeMessage("Request for this media already exists.").shouldNotBeNull()
		listOf(null, "", "http://radarr:7878/api", "ApiKey=1", "Bad token", "id 0123456789abcdef0123", "x".repeat(300)).forEach {
			safeMessage(it).shouldBeNull()
		}
	}
})
