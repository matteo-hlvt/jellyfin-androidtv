package app.crackflix.tv.seerr.http

import app.crackflix.tv.seerr.SeerrOrigin
import okhttp3.Authenticator
import okhttp3.ConnectionPool
import okhttp3.ConnectionSpec
import okhttp3.CookieJar
import okhttp3.Dispatcher
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import java.io.IOException
import java.time.Duration

private val connectTimeout = Duration.ofSeconds(10)

// Seerr asks TMDB, Radarr and Sonarr while the caller waits.
private val answerTimeout = Duration.ofSeconds(30)
private val callTimeout = Duration.ofSeconds(60)

/**
 * A client that never follows a redirect, never answers an authentication challenge and keeps no cookies or cache by itself.
 * These rules are applied after [configure], so it cannot loosen them.
 */
internal fun seerrOkHttp(origin: SeerrOrigin, configure: OkHttpClient.Builder.() -> Unit): OkHttpClient = OkHttpClient.Builder()
	.connectTimeout(connectTimeout)
	.readTimeout(answerTimeout)
	.writeTimeout(answerTimeout)
	.callTimeout(callTimeout)
	.apply(configure)
	.dispatcher(Dispatcher())
	.connectionPool(ConnectionPool())
	.connectionSpecs(listOf(if (origin.url.isHttps) ConnectionSpec.MODERN_TLS else ConnectionSpec.CLEARTEXT))
	.followRedirects(false)
	.followSslRedirects(false)
	.cookieJar(CookieJar.NO_COOKIES)
	.authenticator(Authenticator.NONE)
	.proxyAuthenticator(Authenticator.NONE)
	.cache(null)
	.addInterceptor { chain ->
		chain.request().tag(SendTracker::class)?.reachedNetworkLayer = true
		chain.proceed(chain.request())
	}
	.addNetworkInterceptor(SendOnce)
	.build()

/**
 * Turning off connection retries is not enough to keep OkHttp from repeating a write: it also repeats a call after a 503 with
 * `Retry-After: 0`. The header is hidden from it, and as a second line a limited call that shows up here again is stopped.
 */
private object SendOnce : Interceptor {
	override fun intercept(chain: Interceptor.Chain) = chain.request().let { request ->
		val tracker = request.tag(SendTracker::class)
		if (tracker != null) {
			if (tracker.limited && tracker.sent) throw IOException("A write is sent only once")
			tracker.sent = true
		}
		val response = chain.proceed(request)
		if (tracker?.limited == true) response.newBuilder().removeHeader("Retry-After").build() else response
	}
}
