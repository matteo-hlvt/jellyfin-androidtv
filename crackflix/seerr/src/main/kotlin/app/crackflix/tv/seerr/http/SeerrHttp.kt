package app.crackflix.tv.seerr.http

import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.GateCredential
import app.crackflix.tv.seerr.SeerrEvent
import app.crackflix.tv.seerr.SeerrOrigin
import app.crackflix.tv.seerr.UnreachableReason
import app.crackflix.tv.seerr.appCode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import okhttp3.Call
import okhttp3.Cookie
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import java.net.URLEncoder
import javax.net.ssl.SSLException
import kotlin.coroutines.EmptyCoroutineContext
import kotlin.coroutines.resume
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

internal enum class Method { GET, POST, DELETE }

/** One call to `/api/v1/…`. It has no `toString`, because query and body may carry a Quick Connect secret. */
internal class ApiCall(
	val method: Method,
	val path: List<String>,
	val query: List<Pair<String, String>> = emptyList(),
	val body: JsonObject? = null,
) {
	val route: String get() = path.joinToString("/") { segment -> if (segment.all(Char::isDigit)) "{id}" else segment }
}

/** HTTP for one profile and one origin: own connections, own cookies. The caller decides what an answer means. */
internal class SeerrHttp(
	private val origin: SeerrOrigin,
	private val dispatcher: CoroutineDispatcher,
	private val gateCredential: suspend () -> GateCredential?,
	private val onEvent: (SeerrEvent) -> Unit,
	configure: OkHttpClient.Builder.() -> Unit,
) {
	val cookies = SessionCookies(origin)
	private val reads = seerrOkHttp(origin, configure)

	// Same connections, but a write goes out at most once.
	private val writes = reads.newBuilder().retryOnConnectionFailure(false).build()

	/** For a call that nothing can speak against. */
	suspend fun send(call: ApiCall): Reply = checkNotNull(sendIf(call) { true })

	/**
	 * Sends a call unless something speaks against it at the last moment. Until here the gate's credential may have taken its time, and
	 * meanwhile the profile can have changed or another session can lie in the jar.
	 *
	 * @param mayLeave Asked once, directly before the call goes out, with the number of the session whose cookie it carries. See
	 * [SessionCookies.session]. It must not block.
	 * @return Null if it was not allowed to leave. Nothing was sent then.
	 */
	suspend fun sendIf(call: ApiCall, mayLeave: (session: Long) -> Boolean): Reply? {
		val credential = usableCredential()
		val start = TimeSource.Monotonic.markNow()
		val reply = suspendCancellableCoroutine { continuation ->
			val url = url(call)
			val load = cookies.loadFor(url)
			val http = (if (call.method == Method.GET) reads else writes).newCall(request(call, url, load.cookies, credential))
			continuation.invokeOnCancellation { http.cancel() }
			dispatcher.dispatch(continuation.context) {
				continuation.resume(if (continuation.isActive && mayLeave(load.session)) execute(http, load.session) else null)
			}
		}
		if (reply != null) {
			val took = start.elapsedNow().takeIf { reply is Reply.Answer }
			onEvent(SeerrEvent.Call(call.method.name, call.route, reply.toString(), took))
		}
		return reply
	}

	/** Ends everything that is still running. Closing connections may block, so that part leaves the calling thread. */
	fun shutdown() {
		cookies.close()
		dispatcher.dispatch(EmptyCoroutineContext) {
			reads.dispatcher.cancelAll()
			reads.connectionPool.evictAll()
		}
	}

	/** A source that fails, takes forever or returns something that cannot be a header is the same as one that has nothing. */
	private suspend fun usableCredential(): GateCredential? {
		val credential = withTimeoutOrNull(credentialTimeout) { appCode(gateCredential) }
		val isUsable = when (credential) {
			is GateCredential.Bearer -> headerValue.matches(credential.token.reveal())
			is GateCredential.Cookie -> headerValue.matches(credential.name) && headerValue.matches(credential.value.reveal())
			null -> false
		}
		return credential.takeIf { isUsable }
	}

	private fun request(call: ApiCall, url: HttpUrl, stored: List<Cookie>, credential: GateCredential?): Request {
		check(origin.owns(url)) { "Refusing to leave the configured origin" }
		val builder = Request.Builder().url(url)
			.header("Accept", "application/json")
			.header("User-Agent", "CrackflixTV")
			.tag(SendTracker::class, SendTracker(limited = call.method != Method.GET))
		val pairs = stored.map { it.name to it.value } +
			listOfNotNull((credential as? GateCredential.Cookie)?.let { it.name to it.value.reveal() })
		if (pairs.isNotEmpty()) builder.header("Cookie", pairs.joinToString("; ") { (name, value) -> "$name=$value" })
		if (credential is GateCredential.Bearer) builder.header("Authorization", "Bearer ${credential.token.reveal()}")
		when (call.method) {
			Method.GET -> builder.get()
			Method.DELETE -> builder.delete()
			Method.POST -> builder.post((call.body ?: JsonObject(emptyMap())).toString().toRequestBody(JSON_TYPE))
		}
		if (call.method != Method.GET) {
			stored.firstOrNull { it.name == SessionCookies.CSRF_COOKIE }?.let { builder.header("X-XSRF-TOKEN", it.value) }
		}
		return builder.build()
	}

	private fun url(call: ApiCall): HttpUrl = origin.url.newBuilder().apply {
		addPathSegments("api/v1")
		call.path.forEach(::addPathSegment)
		call.query.forEach { (name, value) -> addEncodedQueryParameter(name, encode(value)) }
	}.build()

	@Suppress("TooGenericExceptionCaught") // An exception here would end the thread without ever answering the caller.
	private fun execute(call: Call, session: Long): Reply = try {
		call.execute().use { response ->
			cookies.store(response.request.url, response.headers, askedIn = session)
			classify(response.raw(), origin)
		}
	} catch (error: Exception) {
		Reply.NoAnswer(AccessProblem.Unreachable(error.toReason()), maybeProcessed = !call.certainlyNotSent(error))
	}

	private fun Call.certainlyNotSent(error: Exception) = request().tag(SendTracker::class)?.certainlyNotSent(error) == true

	private fun Response.raw(): RawResponse {
		val source = body.source()
		if (source.request(MAX_BODY_BYTES + 1)) throw IOException("Answer too large")
		return RawResponse(code, header("Content-Type"), header("Location"), source.readUtf8())
	}

	private companion object {
		val credentialTimeout = 30.seconds
		const val MAX_BODY_BYTES = 8L * 1024 * 1024
		val headerValue = Regex("[!-:<-~]+")
		val JSON_TYPE = "application/json".toMediaType()

		/** Seerr rejects a query with any reserved character left unescaped, among them `*`, which OkHttp and [URLEncoder] keep. */
		fun encode(value: String): String = URLEncoder.encode(value, "UTF-8").replace("+", "%20").replace("*", "%2A")
	}
}

private fun Exception.toReason() = when (this) {
	is UnknownHostException -> UnreachableReason.DNS
	is SSLException -> UnreachableReason.TLS
	is InterruptedIOException -> UnreachableReason.TIMEOUT
	else -> UnreachableReason.CONNECTION
}

/** Follows one call through OkHttp to answer: can Seerr have seen it? */
internal class SendTracker(val limited: Boolean) {
	@Volatile var reachedNetworkLayer = false
	@Volatile var sent = false

	fun certainlyNotSent(error: Exception): Boolean = when {
		sent -> false
		reachedNetworkLayer -> true
		// An interceptor of the app answered in place of the network. Only these say for sure that nothing was sent.
		else -> error is UnknownHostException || error is ConnectException || error is NoRouteToHostException
	}
}
