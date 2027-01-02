package app.crackflix.tv.seerr

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/**
 * Reads and writes sessions in the app's [SessionStore]. One at a time, so that a save which is still running when a profile signs out
 * cannot come after the removal.
 */
internal class SessionVault(private val store: SessionStore, private val origin: SeerrOrigin) {
	private val lock = Mutex()

	/** The key is stored with the cookies, so a store that mixes up its entries is noticed before a cookie is sent. */
	@Serializable
	private class Entry(val version: Int, val serverId: String, val userId: String, val origin: String, val cookies: List<String>) {
		override fun toString(): String = "Entry(redacted)"
	}

	suspend fun load(profile: ProfileKey): List<String> = lock.withLock { read(profile) }

	/**
	 * @param stillWanted Asked before and after the store does its work. A no leaves nothing in the store.
	 * @return Whether the session is in the store now.
	 */
	suspend fun save(profile: ProfileKey, cookies: List<String>, stillWanted: () -> Boolean): Boolean = lock.withLock {
		if (!stillWanted()) return@withLock false
		val entry = Entry(VERSION, profile.serverId, profile.userId, origin.value, cookies)
		var isKept = false
		try {
			val isSaved = appCode { store.save(key(profile), Secret(Json.encodeToString(Entry.serializer(), entry))) } != null
			isKept = isSaved && stillWanted()
		} finally {
			// Also reached when saving was cancelled, which does not mean that nothing was written.
			if (!isKept) withContext(NonCancellable) { appCode { store.remove(key(profile)) } }
		}
		isKept
	}

	/** @return The cookies that were stored, for ending the session on the server. */
	suspend fun remove(profile: ProfileKey): List<String> = lock.withLock {
		read(profile).also { appCode { store.remove(key(profile)) } }
	}

	/** A broken store costs the comfort of staying linked, nothing else. */
	private suspend fun read(profile: ProfileKey): List<String> {
		val text = appCode { store.load(key(profile)) }?.reveal() ?: return emptyList()
		val entry = try {
			Json.decodeFromString(Entry.serializer(), text)
		} catch (_: SerializationException) {
			null
		}
		val belongs = entry != null && entry.version == VERSION && entry.origin == origin.value &&
			entry.serverId == profile.serverId && entry.userId == profile.userId
		return if (belongs) entry.cookies else emptyList()
	}

	private fun key(profile: ProfileKey) = SessionKey(profile, origin)

	private companion object {
		const val VERSION = 1
	}
}
