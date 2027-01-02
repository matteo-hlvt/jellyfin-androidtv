package app.crackflix.tv.config

import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.net.URI
import java.util.Locale
import java.util.UUID

/**
 * What this build knows about the installation it is meant for. The values are set at build time, outside the repository, and are
 * all optional: see `crackflix/README.md`.
 */
data class Deployment(
	/** The Jellyfin server a TV that knows none yet signs in to. Without one it asks for a server first. */
	val serverUrl: String? = null,
	/** Page the QR code on the sign-in screen opens, with the code of the TV in place of "{code}". Null leaves only the numeric code. */
	val signInUrl: String? = null,
	/** Where the newest APK is. Its description has the same address with ".json" behind it. Null when the app is updated by hand. */
	val updateUrl: String? = null,
	/** Address of the request server. Null when this build has none. */
	val seerrUrl: String? = null,
	/** The Jellyfin server whose accounts the request server uses. Requests are not available on any other server. */
	val seerrServerId: UUID? = null,
	/** Shows invented titles in place of the request server. Only debug builds can. */
	val hasDemoRequests: Boolean = false,
	/** Short line under the logo on the sign-in screens. */
	val byline: String? = null,
) {
	companion object {
		fun fromBuild() = of(
			serverUrl = BuildConfig.CRACKFLIX_SERVER_URL,
			signInUrl = BuildConfig.CRACKFLIX_SIGN_IN_URL,
			updateUrl = BuildConfig.CRACKFLIX_UPDATE_URL,
			seerrUrl = BuildConfig.CRACKFLIX_SEERR_URL,
			seerrServerId = BuildConfig.CRACKFLIX_SEERR_SERVER_ID,
			byline = BuildConfig.CRACKFLIX_BYLINE,
		).copy(hasDemoRequests = BuildConfig.CRACKFLIX_SEERR_DEMO.toBoolean())

		/** Drops everything that is empty or not usable. Only a media server on the local network may be without encryption. */
		fun of(
			serverUrl: String,
			signInUrl: String,
			updateUrl: String,
			seerrUrl: String,
			seerrServerId: String,
			byline: String,
		) = Deployment(
			serverUrl = serverUrl.takeIf { isUrl(it, "https", "http") },
			signInUrl = signInUrl.takeIf { isUrl(it.replace("{code}", ""), "https") },
			updateUrl = updateUrl.takeIf { isUrl(it, "https") },
			seerrUrl = seerrUrl.takeIf { isUrl(it, "https") },
			seerrServerId = seerrServerId.lowercase(Locale.ROOT).toUUIDOrNull(),
			byline = byline.trim().ifEmpty { null },
		)

		private fun isUrl(value: String, vararg schemes: String): Boolean =
			runCatching { URI(value) }.getOrNull()?.let { it.scheme?.lowercase(Locale.ROOT) in schemes && !it.host.isNullOrEmpty() } ?: false
	}
}
