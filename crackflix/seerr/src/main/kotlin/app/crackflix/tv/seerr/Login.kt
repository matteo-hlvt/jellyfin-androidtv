package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.SeerrHttp
import app.crackflix.tv.seerr.http.SessionCookies
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

internal class SingleUse {
	private val used = AtomicBoolean(false)

	/** True for the first caller only. */
	fun claim(): Boolean = used.compareAndSet(false, true)
}

/** One write, seen from the race between sending it and giving it up. Whichever comes first is final. */
internal class Departure {
	private enum class Stage { WAITING, LEFT, CALLED_OFF }

	private val stage = AtomicReference(Stage.WAITING)

	/** True if the write may go out now. */
	fun leave(): Boolean = stage.compareAndSet(Stage.WAITING, Stage.LEFT)

	/** True if it has not gone out and never will. */
	fun callOff(): Boolean = stage.compareAndSet(Stage.WAITING, Stage.CALLED_OFF) || stage.get() == Stage.CALLED_OFF
}

/**
 * Everything that belongs to one stay of one profile: HTTP state, the verified account, running work. It is never handed on. When the
 * profile changes, the whole object is thrown away and a new one starts from nothing, even if the same person comes back.
 */
internal class Login(
	val generation: Long,
	val active: ActiveProfile,
	val profile: ProfileKey,
	val isPaired: Boolean,
	val http: SeerrHttp,
	val scope: CoroutineScope,
	private val endSession: (ProfileKey, List<String>) -> Unit,
) {
	/** Guards everything that starts, checks or replaces the session. */
	val sessionLock = Mutex()

	/** Set only after `/auth/me` named the active Jellyfin user, cleared as soon as that is in doubt. */
	@Volatile var verified: Verified? = null

	@Volatile var settings: SeerrSettings? = null

	/** A session was opened that is not in the store yet. When it is dropped, nobody has its cookie any more, so it has to be ended. */
	@Volatile var hasUnkeptSession = false
	val titles = TitleCache()
	val writes = WritesInFlight()

	/** What `/auth/me` said, and about which session. See [SessionCookies.session]. */
	class Verified(val account: SeerrAccount, val session: Long) {
		fun isSameAs(other: Verified?) = other != null && other.session == session && other.account.id == account.id
	}

	/** Forgets the session, and ends it on the server unless it is kept in the store. */
	fun dropSession() {
		verified = null
		titles.clear()
		// Read first: of two callers at the same time, the one that gets the cookies must also know what to do with them.
		val unkept = hasUnkeptSession
		val cookies = http.cookies.dropSession()
		if (unkept && cookies.isNotEmpty()) endSession(profile, cookies)
		hasUnkeptSession = false
	}

	/** Stops everything. The object is of no use afterwards. */
	fun end() {
		scope.cancel(LoginEndedException())
		dropSession()
		http.shutdown()
	}

	override fun toString(): String = "Login($generation, $profile)"
}

/** Thrown inside the library when a login is over. It ends a chain of calls at any depth and never reaches the app. */
internal class LoginEndedException : CancellationException("The active profile changed")

/**
 * Runs [block] as part of the login: it is cancelled when the profile changes and also when the caller goes away.
 *
 * @param mayStop Asked when the caller is cancelled. No lets the work finish, for a write that is already on its way.
 * @throws LoginEndedException if the login ended before the result could be handed over.
 */
internal suspend fun <T> Login.run(mayStop: () -> Boolean = { true }, block: suspend () -> T): T {
	val work = scope.async { block() }
	return try {
		work.await()
	} catch (error: CancellationException) {
		if (mayStop()) work.cancel()
		currentCoroutineContext().ensureActive()
		// The caller is still there, so it was the login that ended.
		throw error as? LoginEndedException ?: LoginEndedException()
	}
}

/** Titles of requested films and series, so that a list of requests does not look each of them up again. */
internal class TitleCache {
	private val entries = object : LinkedHashMap<TitleKey, TitleSummary>(16, 0.75f, true) {
		override fun removeEldestEntry(eldest: MutableMap.MutableEntry<TitleKey, TitleSummary>?) = size > MAX_ENTRIES
	}

	operator fun get(key: TitleKey): TitleSummary? = synchronized(entries) { entries[key] }
	fun put(key: TitleKey, summary: TitleSummary) = synchronized(entries) { entries[key] = summary }
	fun clear() = synchronized(entries) { entries.clear() }

	private companion object {
		const val MAX_ENTRIES = 300
	}
}

/** What is being written at the moment. A second press on the same thing finds it taken. */
internal class WritesInFlight {
	private val running = mutableSetOf<Any>()

	operator fun contains(target: Any): Boolean = synchronized(running) { target in running }
	fun start(target: Any): Boolean = synchronized(running) { running.add(target) }
	fun finish(target: Any) = synchronized(running) { running.remove(target) }
}
