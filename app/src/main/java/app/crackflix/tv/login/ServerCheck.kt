package app.crackflix.tv.login

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.imageApi
import org.jellyfin.sdk.api.client.extensions.systemApi
import timber.log.Timber
import java.time.LocalDate
import kotlin.time.Duration
import kotlin.time.measureTime

/** What the sign-in pages want to know from a server before anyone has signed in. */
interface ServerCheck {
	/** How long the server took to answer. Null when it did not. */
	suspend fun ping(address: String): Duration?

	/** Address of the picture for the sign-in page. */
	fun splashUrl(address: String): String
}

class JellyfinServerCheck(private val jellyfin: Jellyfin) : ServerCheck {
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
	 * the address has the date in it, which the server ignores. It answers "not modified" to anything in its own `tag` parameter.
	 */
	override fun splashUrl(address: String): String = jellyfin.createApi(address).imageApi.getSplashscreenUrl().toHttpUrl().newBuilder()
		.setQueryParameter("day", LocalDate.now().toString())
		.build()
		.toString()
}
