package app.crackflix.tv.seerr

import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The one place this library talks to: scheme, host and port of a Seerr server.
 * Create it with [parse]; everything that is not plain `https://host[:port]` is refused.
 */
class SeerrOrigin private constructor(internal val url: HttpUrl) {
	/** For example `https://requests.example.com` or `https://requests.example.com:8443`. */
	val value: String = url.toString().removeSuffix("/")

	internal fun owns(other: HttpUrl): Boolean = other.scheme == url.scheme && other.host == url.host && other.port == url.port

	override fun equals(other: Any?): Boolean = other is SeerrOrigin && other.value == value
	override fun hashCode(): Int = value.hashCode()
	override fun toString(): String = value

	companion object {
		private val LOOPBACK = setOf("localhost", "127.0.0.1", "::1")

		/** Null unless [address] is an HTTPS address without user name, path, query or fragment. */
		fun parse(address: String): SeerrOrigin? = bare(address)?.takeIf { it.isHttps }?.let(::SeerrOrigin)

		/** Tests run a server on this machine without a certificate. No other host may be addressed in the clear. */
		internal fun forLoopback(address: String): SeerrOrigin? = bare(address)?.takeIf { it.host in LOOPBACK }?.let(::SeerrOrigin)

		private fun bare(address: String): HttpUrl? = address.trim().toHttpUrlOrNull()?.takeIf { url ->
			url.username.isEmpty() && url.password.isEmpty() && url.encodedPath == "/" && url.query == null && url.fragment == null
		}
	}
}
