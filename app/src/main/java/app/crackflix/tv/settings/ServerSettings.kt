package app.crackflix.tv.settings

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.preference.Preference
import java.util.UUID

/**
 * The settings a profile keeps on the server, where its other devices find them too. A change applies right away and is sent in the
 * background. When the server does not take it, the old value comes back.
 *
 * Use it on the main thread.
 *
 * @param scope outlives the page, so leaving it does not lose the last change.
 * @param profile the profile that is signed in.
 */
internal class ServerSettings(
	private val preferences: UserSettingPreferences,
	scope: CoroutineScope,
	private val profile: () -> UUID?,
) {
	/** Profile the current values were loaded for. Until then they may be defaults, or belong to the profile before. */
	private var loadedFor: UUID? = null

	/** How to undo everything that is not on the server yet, by the key of the preference. */
	private val undo = HashMap<String, () -> Unit>()
	private val changed = Channel<Unit>(Channel.CONFLATED)

	/** Held while values are on their way, so an answer never replaces something newer. */
	private val access = Mutex()
	private val _failures = Channel<Unit>(Channel.CONFLATED)

	/** Emits after a change was taken back. */
	val failures: Flow<Unit> = _failures.receiveAsFlow()

	/** Whether the values are known. They must not be changed before, because saving writes all of them. */
	val isLoaded: Boolean get() = loadedFor != null && loadedFor == profile()

	/** Whether the last attempt to get them did not work out. */
	var hasFailed = false
		private set

	init {
		scope.launch {
			for (change in changed) send()
		}
	}

	/** Gets the values from the server. Returns whether that worked out. */
	suspend fun load(): Boolean = access.withLock {
		val user = profile() ?: return false
		val isUnsaved = isLoaded && undo.isNotEmpty()
		if (!isUnsaved) hasFailed = !preferences.update()
		if (!hasFailed && profile() == user) loadedFor = user
		isLoaded
	}

	fun <T : Any> value(preference: Preference<T>) = shared(preference.key, preferences.stored(preference))

	fun <T : Enum<T>> choice(preference: Preference<T>) = shared(preference.key, preferences.storedChoice(preference))

	private fun <T> shared(key: String, stored: StoredValue<T>) =
		StoredValue(stored.default, { stored.current }, { change(key, stored, it) })

	private fun <T> change(key: String, stored: StoredValue<T>, value: T) {
		val previous = stored.current
		if (!isLoaded || value == previous) return
		undo.getOrPut(key) { { stored.current = previous } }
		stored.current = value
		changed.trySend(Unit)
	}

	private suspend fun send(): Unit = access.withLock {
		val user = loadedFor
		do {
			val sent = HashMap(undo)
			undo.clear()
			if (!isLoaded || preferences.commit() || profile() != user) return
			sent.forEach { (key, restore) -> undo[key] = restore }
			// A later change is another attempt, which includes this one.
		} while (changed.tryReceive().isSuccess)
		undo.values.forEach { it() }
		undo.clear()
		_failures.send(Unit)
	}
}
