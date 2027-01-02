package app.crackflix.tv.seerr

import okhttp3.Interceptor
import okhttp3.OkHttpClient

/**
 * Which Seerr is used, and for which Jellyfin server.
 *
 * @property jellyfinServerId The Jellyfin server this Seerr belongs to. Profiles of other servers never reach it.
 * @property language Language for titles and descriptions as an ISO 639-1 code, read anew for each call. Null leaves it to Seerr.
 * @property country Country of the viewer as an ISO 3166-1 code, for age ratings.
 */
class SeerrConfig private constructor(
	val origin: SeerrOrigin,
	val jellyfinServerId: String,
	val language: () -> String?,
	val country: () -> String?,
	internal val http: OkHttpClient.Builder.() -> Unit,
) {
	/** @param demoServer Answers in place of the network, for a demo mode. Leave it out for a real Seerr. */
	constructor(
		origin: SeerrOrigin,
		jellyfinServerId: String,
		language: () -> String? = { null },
		country: () -> String? = { null },
		demoServer: Interceptor? = null,
	) : this(origin, jellyfinServerId, language, country, { demoServer?.let(::addInterceptor) })

	internal companion object {
		/** Lets a test shorten timeouts or trust its own certificate. */
		fun forTest(origin: SeerrOrigin, jellyfinServerId: String, http: OkHttpClient.Builder.() -> Unit) =
			SeerrConfig(origin, jellyfinServerId, { null }, { null }, http)
	}
}
