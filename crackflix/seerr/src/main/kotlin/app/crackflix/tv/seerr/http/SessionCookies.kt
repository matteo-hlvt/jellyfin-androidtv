package app.crackflix.tv.seerr.http

import app.crackflix.tv.seerr.SeerrOrigin
import okhttp3.Cookie
import okhttp3.Headers
import okhttp3.HttpUrl

/**
 * Seerr's own cookies of one profile. Cookies of the gate are never kept here: they come from the credential source for each call,
 * so an expired one cannot linger. After [close] the jar is empty for good and late answers cannot fill it again.
 */
internal class SessionCookies(private val origin: SeerrOrigin) {
	/** What one call takes along, and which [session] that was. */
	class Load(val cookies: List<Cookie>, val session: Long)

	private val lock = Any()
	private var cookies = emptyList<Cookie>()
	private var closed = false
	private var changes = 0L

	/**
	 * Another number whenever the session cookie was replaced or dropped. Whatever was found out about a session holds only for as
	 * long as this stays the same.
	 */
	val session: Long get() = synchronized(lock) { changes }

	val hasSession: Boolean get() = synchronized(lock) { cookies.any(::isSession) }

	/**
	 * Keeps what an answer sets.
	 *
	 * @param askedIn The session of the call. If that is over by now, the answer cannot bring a session in: nobody waits for it any more.
	 */
	fun store(url: HttpUrl, headers: Headers, askedIn: Long) {
		if (!origin.owns(url)) return
		val fresh = Cookie.parseAll(url, headers)
		synchronized(lock) { add(if (askedIn == changes) fresh else fresh.filterNot(::isSession)) }
	}

	fun restore(serialized: List<String>) = add(serialized.mapNotNull { Cookie.parse(origin.url, it) })

	fun serialize(): List<String> = synchronized(lock) { cookies.map { it.toString() } }

	fun loadFor(url: HttpUrl): Load = synchronized(lock) {
		val now = System.currentTimeMillis()
		Load(if (origin.owns(url)) cookies.filter { it.matches(url) && it.expiresAt > now } else emptyList(), changes)
	}

	/**
	 * Takes the session out. The cookies of the CSRF protection stay: they say nothing about anybody, and without them Seerr would refuse
	 * the next sign-in.
	 *
	 * @return All that is needed to end the session on the server, or nothing if there was none.
	 */
	fun dropSession(): List<String> = synchronized(lock) {
		val dropped = if (hasSession) serialize() else emptyList()
		cookies = cookies.filterNot(::isSession)
		changes++
		dropped
	}

	fun close() = synchronized(lock) {
		closed = true
		cookies = emptyList()
		changes++
	}

	private fun add(fresh: List<Cookie>) = synchronized(lock) {
		if (closed) return@synchronized
		val before = cookies.filter(::isSession).map { it.value }
		for (cookie in fresh.filter { it.name in SEERR_COOKIES }) {
			val others = cookies.filterNot { it.name == cookie.name && it.path == cookie.path && it.domain == cookie.domain }
			cookies = if (cookie.expiresAt > System.currentTimeMillis()) others + cookie else others
		}
		if (cookies.filter(::isSession).map { it.value } != before) changes++
	}

	private fun isSession(cookie: Cookie) = cookie.name == SESSION_COOKIE

	override fun toString(): String = "SessionCookies(redacted)"

	companion object {
		const val SESSION_COOKIE = "connect.sid"

		/** Set when Seerr's CSRF protection is on. Its value has to come back as a header with every write. */
		const val CSRF_COOKIE = "XSRF-TOKEN"
		private val SEERR_COOKIES = setOf(SESSION_COOKIE, CSRF_COOKIE, "_csrf")
	}
}
