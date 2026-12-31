package app.crackflix.tv.login

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import timber.log.Timber
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.time.Duration
import kotlin.time.measureTime

/** What the sign-in pages want to know from a server before anyone has signed in. */
interface ServerCheck {
	/** How long the server took to answer. Null when it did not. */
	suspend fun ping(address: String): Duration?

	/** Address of the picture for the sign-in page. Another one whenever the server has drawn it again. */
	suspend fun splashUrl(address: String): String
}

class JellyfinServerCheck(private val jellyfin: Jellyfin, private val client: OkHttpClient) : ServerCheck {
	override suspend fun ping(address: String): Duration? = withContext(Dispatchers.IO) {
		try {
			val api = jellyfin.createApi(address)
			measureTime { api.systemApi.getPublicSystemInfo() }
		} catch (error: ApiClientException) {
			Timber.i("The server does not answer: ${error::class.simpleName}")
			null
		}
	}

	/**
	 * The server draws this picture again as its library changes, while the address stays the same and pictures are kept by address. So
	 * the address has the time of the drawing in it, which the server ignores. Its own `tag` parameter is no use: it answers "not
	 * modified" to whatever is in there.
	 */
	override suspend fun splashUrl(address: String): String = withContext(Dispatchers.IO) {
		val url = jellyfin.createApi(address).imageApi.getSplashscreenUrl().toHttpUrl()
		// Nothing changed since now, so the answer has the time but not the picture
		val request = Request.Builder().url(url).header("If-Modified-Since", Instant.now().toHttpDateString()).build()
		val drawn = try {
			client.newCall(request).execute().use { it.headers.getInstant("Last-Modified") }
		} catch (error: IOException) {
			Timber.i("Unable to ask for the age of the picture: ${error::class.simpleName}")
			null
		}
		url.newBuilder().setQueryParameter("drawn", drawn?.epochSecond?.toString() ?: LocalDate.now().toString()).build().toString()
	}
}

private fun Instant.toHttpDateString() = DateTimeFormatter.RFC_1123_DATE_TIME.format(atZone(ZoneOffset.UTC))
