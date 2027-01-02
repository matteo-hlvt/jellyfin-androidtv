package app.crackflix.tv.seerr.fake

import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.time.Instant

/**
 * A Seerr without network: it answers calls to one origin from memory, with the status codes, texts and shapes of Seerr 3.4.0, behind
 * a sign-in gate that can be closed. Tests use it to stage failures; a debug build can use it as a demo server.
 *
 * It ships with the accounts [MAYA] and [JONAS]. Other Jellyfin users get an account when they first sign in, unless
 * [newAccountsAllowed] is off.
 */
class FakeSeerr(
	private val origin: String = "https://seerr.example.com",
	private val now: () -> Instant = Instant::now,
) : Interceptor {
	private val lock = Any()
	private val routes = FakeRoutes(this, now)
	private val faults = mutableListOf<Pair<String, Fault>>()
	private val recordedCalls = mutableListOf<FakeCall>()
	private val recordedWrites = mutableListOf<FakeWrite>()

	/** Set to have the gate ask for this value in its cookie `_gate`. Null leaves it open. */
	@Volatile var gateCookie: String? = null
	@Volatile var gateStyle = GateStyle.UNAUTHORIZED

	/** Set to have every call answered with this code, as a proxy does while Seerr restarts. */
	@Volatile var down: Int? = null

	/** Pause before each answer, for a demo. It blocks a real thread. */
	@Volatile var latencyMillis = 0L
	@Volatile var newAccountsAllowed = true
	@Volatile var partialRequests = true
	@Volatile var enabled4k = false

	/** Seerr's own protection against forged calls: every write has to repeat the value of a cookie in a header. */
	@Volatile var csrfProtection = false
	@Volatile var mediaServerType = 2

	/** Replaces the owner named in the answer to a new request, to stage the worst case. */
	@Volatile var recordRequestsAs: Int? = null

	/** Leaves `requestedBy` out of the answer to a new request. */
	@Volatile var hideOwner = false

	/** Lists requests of everybody although only one account was asked for. */
	@Volatile var ignoreOwnerFilter = false

	/** Every new session belongs to this account, whoever approved the code. */
	@Volatile var signInAs: Int? = null

	/** `/auth/me` then does not say which Jellyfin user an account belongs to. */
	@Volatile var hideJellyfinId = false

	/** Runs on the calling thread before a call is executed. The place to change the profile in the middle of something. */
	@Volatile var beforeCall: (FakeCall) -> Unit = {}

	/** Runs after a call was executed and before its answer is delivered. */
	@Volatile var beforeAnswer: (FakeCall) -> Unit = {}

	val calls: List<FakeCall> get() = synchronized(lock) { recordedCalls.toList() }

	/** Every request made or taken back, with the account it ran as. */
	val writes: List<FakeWrite> get() = synchronized(lock) { recordedWrites.toList() }

	/** Lets [fault] happen to the next call whose path starts with [path], for example `request`. */
	fun failNext(path: String, fault: Fault) = synchronized(lock) { faults += path to fault }

	fun fillCatalog(count: Int) = synchronized(lock) { routes.catalog.fill(count) }

	fun clearRecords() = synchronized(lock) {
		recordedCalls.clear()
		recordedWrites.clear()
	}

	fun account(id: Int): FakeAccount? = synchronized(lock) { routes.accounts[id] }

	fun setAccount(account: FakeAccount) = synchronized(lock) { routes.accounts[account.id] = account }

	/** What Jellyfin does when somebody approves a code with their own session. */
	fun approveCode(code: String, jellyfinUserId: String): Boolean = synchronized(lock) { routes.approve(code, jellyfinUserId) }

	/** Ends all sessions, as if they had run out. */
	fun expireSessions() = synchronized(lock) { routes.sessions.clear() }

	val openSessions: List<Int> get() = synchronized(lock) { routes.sessions.values.toList() }

	/** Creates a request as if the account had made it elsewhere. @return Its id. */
	fun addRequest(accountId: Int, type: String, tmdbId: Int, seasons: List<Int> = emptyList(), is4k: Boolean = false): Int =
		synchronized(lock) { routes.library.run { add(obtain(type, tmdbId), accountId, is4k, seasons, approved = false).id } }

	fun approve(requestId: Int) = change(requestId) { routes.library.approve(it) }
	fun decline(requestId: Int) = change(requestId) { routes.library.decline(it) }
	fun fail(requestId: Int) = change(requestId) { routes.library.fail(it) }
	fun complete(requestId: Int) = change(requestId) { routes.library.complete(it) }

	/**
	 * @param progress From 0 to 1.
	 * @param episodes How many episodes of a series come in this one download.
	 */
	fun download(requestId: Int, progress: Double, episodes: Int = 1) = change(requestId) {
		if (it.status != REQUEST_APPROVED) routes.library.approve(it)
		it.media.download = progress
		it.media.downloadingSeason = it.seasons.firstOrNull()
		it.media.downloadingEpisodes = episodes
	}

	fun blocklist(type: String, tmdbId: Int) = synchronized(lock) {
		routes.library.obtain(type, tmdbId).change(is4k = false, MEDIA_BLOCKLISTED)
	}

	/** Says that a title is in Jellyfin's library as [jellyfinItemId], completely or, for a series, with these [seasons] only. */
	fun addToLibrary(type: String, tmdbId: Int, jellyfinItemId: String, seasons: List<Int> = emptyList()) = synchronized(lock) {
		val media = routes.library.obtain(type, tmdbId)
		media.jellyfinId = jellyfinItemId.replace("-", "")
		seasons.forEach { media.seasons[it] = MEDIA_AVAILABLE }
		media.change(is4k = false, if (seasons.isEmpty()) MEDIA_AVAILABLE else MEDIA_PARTIAL)
	}

	fun requestCount(accountId: Int): Int = synchronized(lock) { routes.library.requests.count { it.ownerId == accountId } }

	/** Fills the library for a demo: one title available, one series in part, one download running. */
	fun addSampleLibrary() {
		val admin = 1
		complete(addRequest(admin, MOVIE, 503))
		complete(addRequest(admin, SERIES, 602, listOf(1)))
		download(addRequest(admin, MOVIE, 504), progress = 0.4)
	}

	private fun change(requestId: Int, block: (FakeRequest) -> Unit) =
		synchronized(lock) { block(routes.library.requests.first { it.id == requestId }) }

	override fun intercept(chain: Interceptor.Chain): Response {
		val request = chain.request()
		val url = request.url
		check("${url.scheme}://${url.host}" == origin) { "A call left the origin" }
		val path = url.encodedPath.removePrefix("/api/v1/")
		val cookies = request.header("Cookie").orEmpty().split("; ").filter { "=" in it }
			.associate { it.substringBefore("=") to it.substringAfter("=") }
		val call = FakeCall(
			method = request.method,
			path = path,
			query = url.queryParameterNames.associateWith { url.queryParameter(it).orEmpty() },
			accountId = synchronized(lock) { routes.sessions[cookies[SESSION_COOKIE]] },
			cookies = cookies,
		)
		val fault = synchronized(lock) {
			recordedCalls += call
			faults.firstOrNull { path.startsWith(it.first) }?.also(faults::remove)?.second
		}
		beforeCall(call)
		if (latencyMillis > 0) Thread.sleep(latencyMillis)
		when (fault) {
			Fault.NoConnection -> throw ConnectException("No connection")
			Fault.LostCall -> throw SocketTimeoutException("timeout")
			is Fault.Answer -> return FakeAnswer(fault.code, fault.body).toResponse(request)
			Fault.LostAnswer, null -> Unit
		}
		val inFront = blockedByGate(call, request) ?: down?.let { FakeAnswer(it, "<html>Bad gateway</html>", type = "text/html") }
		val answer = inFront ?: withCsrfProtection(call, request) { synchronized(lock) { execute(call, request) } }
		beforeAnswer(call)
		if (fault == Fault.LostAnswer) throw SocketTimeoutException("timeout")
		return answer.toResponse(request)
	}

	private fun execute(call: FakeCall, request: Request): FakeAnswer {
		val body = request.body?.let { body -> Buffer().also(body::writeTo).readUtf8() }?.takeIf { it.isNotEmpty() }
		if (request.method != "GET" && call.path.startsWith("request")) {
			recordedWrites += FakeWrite(request.method, call.path, call.accountId, body)
		}
		return FakeApiSpec.violation(call, request.url)?.let { FakeAnswer.error(400, it) } ?: routes.answer(call, body)
	}

	private fun blockedByGate(call: FakeCall, request: Request): FakeAnswer? {
		val expected = gateCookie ?: return null
		val bearer = request.header("Authorization")
		if (call.cookies[GATE_COOKIE] == expected || bearer == "Bearer $expected") return null
		return when (gateStyle) {
			GateStyle.UNAUTHORIZED -> FakeAnswer(401, "{}")
			GateStyle.REDIRECT -> FakeAnswer(302, "", headers = listOf("Location" to "https://login.example.com/realms/home/auth"))
			GateStyle.SIGN_IN_PAGE -> FakeAnswer(403, "<!DOCTYPE html><html><body>Sign in</body></html>", type = "text/html")
		}
	}

	private fun withCsrfProtection(call: FakeCall, request: Request, answer: () -> FakeAnswer): FakeAnswer {
		if (!csrfProtection) return answer()
		val known = call.cookies["_csrf"]
		if (request.method != "GET" && (known == null || request.header("X-XSRF-TOKEN") != "token-of-$known")) {
			return FakeAnswer.error(403, "invalid csrf token")
		}
		val secret = known ?: "csrf-secret-${synchronized(lock) { recordedCalls.size }}"
		return answer().run {
			val cookies = listOf("_csrf=$secret; Path=/; HttpOnly", "XSRF-TOKEN=token-of-$secret; Path=/")
			FakeAnswer(code, body, type, headers + cookies.map { "Set-Cookie" to "$it; Secure; SameSite=Strict" })
		}
	}

	private fun FakeAnswer.toResponse(request: Request): Response = Response.Builder()
		.request(request)
		.protocol(Protocol.HTTP_1_1)
		.code(code)
		.message("")
		.apply { headers.forEach { (name, value) -> addHeader(name, value) } }
		.header("Content-Type", type)
		.body(body.toResponseBody(type.toMediaType()))
		.build()

	companion object {
		const val SESSION_COOKIE = "connect.sid"
		const val GATE_COOKIE = "_gate"

		val MAYA = FakeAccount(id = 11, jellyfinUserId = "a1b2c3d4e5f60718293a4b5c6d7e8f90", name = "Maya")
		val JONAS = FakeAccount(id = 12, jellyfinUserId = "0f9e8d7c6b5a49382716051423324150", name = "Jonas")
	}
}
