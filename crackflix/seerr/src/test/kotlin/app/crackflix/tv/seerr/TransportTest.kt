package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.http.SeerrHttp
import app.crackflix.tv.seerr.http.SessionCookies
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.JsonObject
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import mockwebserver3.SocketEffect
import okhttp3.Headers.Companion.headersOf
import java.net.ServerSocket
import java.time.Duration
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

private val read = ApiCall(Method.GET, listOf("auth", "me"))
private val write = ApiCall(Method.POST, listOf("request"), body = JsonObject(emptyMap()))

private fun json(code: Int, body: String = "{\"message\":\"x\"}") =
	MockResponse.Builder().code(code).addHeader("Content-Type", "application/json").body(body)

private fun http(origin: String, credential: GateCredential? = null, timeoutMillis: Long = 10_000) = SeerrHttp(
	origin = checkNotNull(SeerrOrigin.forLoopback(origin)),
	dispatcher = Dispatchers.IO,
	gateCredential = { credential },
	onEvent = {},
	configure = {
		// The client must not be talked into any of these.
		followRedirects(true)
		retryOnConnectionFailure(true)
		readTimeout(Duration.ofMillis(timeoutMillis))
	},
)

private suspend fun withServer(
	credential: GateCredential? = null,
	timeoutMillis: Long = 10_000,
	block: suspend (MockWebServer, SeerrHttp) -> Unit,
) {
	val server = MockWebServer().apply { start() }
	val http = http(server.url("/").toString(), credential, timeoutMillis)
	try {
		block(server, http)
	} finally {
		http.shutdown()
		server.close()
	}
}

/** Runs against real sockets, because what OkHttp does with a connection is the point here. */
class TransportTest : FunSpec({
	test("a redirect is not followed and takes no cookie along") {
		withServer { elsewhere, _ ->
			withServer { server, http ->
				http.cookies.restore(listOf("connect.sid=abc; path=/"))
				server.enqueue(MockResponse.Builder().code(302).addHeader("Location", elsewhere.url("/realms/home")).build())
				http.send(read).shouldBeInstanceOf<Reply.NoAnswer>().problem shouldBe AccessProblem.GateBlocked(GateAnswer.REDIRECT)
				server.enqueue(MockResponse.Builder().code(307).addHeader("Location", "/api/v1/other").build())
				http.send(write).shouldBeInstanceOf<Reply.NoAnswer>().problem shouldBe AccessProblem.NotSeerr
				server.requestCount shouldBe 2
				elsewhere.requestCount shouldBe 0
			}
		}
	}

	test("Seerr's cookies are kept by path and domain, others are not kept at all") {
		withServer(GateCredential.Cookie("_gate", Secret("g"))) { server, http ->
			server.enqueue(
				json(200, "{}")
					.addHeader("Set-Cookie", "connect.sid=abc; Path=/; HttpOnly")
					.addHeader("Set-Cookie", "XSRF-TOKEN=csrf; Path=/")
					.addHeader("Set-Cookie", "_csrf=elsewhere; Path=/other")
					.addHeader("Set-Cookie", "_gate=changed; Path=/")
					.addHeader("Set-Cookie", "tracker=1; Path=/")
					.build()
			)
			server.enqueue(json(200, "{\"a\":1}").addHeader("Set-Cookie", "connect.sid=; Path=/; Max-Age=0").build())
			server.enqueue(json(200, "{\"a\":1}").build())
			http.send(read)
			http.send(write)
			http.send(read)
			server.takeRequest().headers["Cookie"] shouldBe "_gate=g"
			val second = server.takeRequest()
			second.headers["Cookie"] shouldBe "connect.sid=abc; XSRF-TOKEN=csrf; _gate=g"
			second.headers["X-XSRF-TOKEN"] shouldBe "csrf"
			server.takeRequest().run {
				headers["Cookie"] shouldBe "XSRF-TOKEN=csrf; _gate=g"
				headers["X-XSRF-TOKEN"].shouldBeNull()
				headers["Accept"] shouldBe "application/json"
			}
		}
	}

	test("a cookie for another domain is refused") {
		withServer { server, http ->
			server.enqueue(json(200, "{}").addHeader("Set-Cookie", "connect.sid=abc; Path=/; Domain=example.com").build())
			http.send(read)
			http.cookies.hasSession shouldBe false
		}
	}

	test("two clients for the same origin share neither cookies nor connections") {
		withServer { server, first ->
			val second = http(server.url("/").toString())
			server.enqueue(json(200, "{}").addHeader("Set-Cookie", "connect.sid=abc; Path=/").build())
			server.enqueue(json(200, "{}").build())
			first.send(read)
			second.send(read)
			server.takeRequest()
			server.takeRequest().run {
				headers["Cookie"].shouldBeNull()
				exchangeIndex shouldBe 0
			}
			second.shutdown()
		}
	}

	test("a write that times out after sending may have been processed and is sent once") {
		withServer(timeoutMillis = 150) { server, http ->
			server.enqueue(json(201).onResponseStart(SocketEffect.Stall).build())
			http.send(write).shouldBeInstanceOf<Reply.NoAnswer>().run {
				problem shouldBe AccessProblem.Unreachable(UnreachableReason.TIMEOUT)
				maybeProcessed shouldBe true
			}
			server.requestCount shouldBe 1
		}
	}

	test("a write whose connection breaks is not repeated, not even on a used connection") {
		withServer { server, http ->
			server.enqueue(json(200, "{\"a\":1}").build())
			server.enqueue(json(201).onResponseStart(SocketEffect.CloseSocket()).build())
			server.enqueue(json(201, "{\"id\":1}").build())
			http.send(read)
			http.send(write).shouldBeInstanceOf<Reply.NoAnswer>().maybeProcessed shouldBe true
			server.requestCount shouldBe 2
		}
	}

	test("a 503 that asks for an immediate retry does not repeat a write") {
		withServer { server, http ->
			server.enqueue(json(503).addHeader("Retry-After", "0").build())
			server.enqueue(json(201, "{\"id\":1}").build())
			http.send(write).shouldBeInstanceOf<Reply.NoAnswer>().problem shouldBe AccessProblem.Down(503)
			server.requestCount shouldBe 1
		}
	}

	test("a write that never got a connection was certainly not processed") {
		val port = ServerSocket(0).use { it.localPort }
		val http = http("http://localhost:$port")
		http.send(write).shouldBeInstanceOf<Reply.NoAnswer>().run {
			problem shouldBe AccessProblem.Unreachable(UnreachableReason.CONNECTION)
			maybeProcessed shouldBe false
		}
		http.shutdown()
	}

	test("an https origin is never spoken to in the clear") {
		// Answers whoever connects without waiting for them to finish, as a plain web server does when it is sent a TLS greeting.
		ServerSocket(0).use { server ->
			val heard = CompletableFuture.supplyAsync {
				server.accept().use { socket ->
					val first = socket.getInputStream().read()
					socket.getOutputStream().write("HTTP/1.1 400 Bad Request\r\n\r\n".toByteArray())
					socket.shutdownOutput()
					// Closing with unread input would reset the connection and could overtake the answer.
					while (socket.getInputStream().read() != -1) Unit
					first
				}
			}
			val http = http("https://localhost:${server.localPort}")
			http.cookies.restore(listOf("connect.sid=abc; path=/; secure"))
			http.send(write).shouldBeInstanceOf<Reply.NoAnswer>().run {
				problem shouldBe AccessProblem.Unreachable(UnreachableReason.TLS)
				maybeProcessed shouldBe false
			}
			// 22 opens a TLS handshake. The first letter of an HTTP call would be something else.
			heard.get(10, TimeUnit.SECONDS) shouldBe 22
			http.shutdown()
		}
	}

	test("an answer to a call of an earlier session brings no session in") {
		val cookies = SessionCookies(ORIGIN)
		fun answer(session: String) = headersOf(
			"Set-Cookie", "connect.sid=$session; Path=/; Secure",
			"Set-Cookie", "XSRF-TOKEN=csrf; Path=/; Secure",
		)
		val before = cookies.session
		cookies.dropSession().shouldBeEmpty()
		cookies.store(ORIGIN.url, answer("late"), askedIn = before)
		cookies.hasSession shouldBe false
		cookies.loadFor(ORIGIN.url).cookies.map { it.name } shouldBe listOf("XSRF-TOKEN")

		cookies.store(ORIGIN.url, answer("abc"), askedIn = cookies.session)
		val session = cookies.session
		// The same session once more is no change, another one is.
		cookies.store(ORIGIN.url, answer("abc"), askedIn = session)
		cookies.session shouldBe session
		cookies.store(ORIGIN.url, answer("def"), askedIn = session)
		cookies.session shouldNotBe session
		cookies.dropSession().size shouldBe 2
		cookies.loadFor(ORIGIN.url).cookies.map { it.name } shouldBe listOf("XSRF-TOKEN")
	}

	test("a closed client keeps no cookie, whatever still arrives") {
		withServer { server, http ->
			http.cookies.close()
			server.enqueue(json(200, "{}").addHeader("Set-Cookie", "connect.sid=abc; Path=/").build())
			http.send(read)
			http.cookies.hasSession shouldBe false
		}
	}
})
