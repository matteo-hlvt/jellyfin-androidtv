package app.crackflix.tv.settings

import org.jellyfin.preference.Preference
import org.jellyfin.preference.store.PreferenceStore

/** A setting that is kept somewhere, and the value it has as long as nobody changes it. */
internal class StoredValue<T>(val default: T, private val read: () -> T, private val write: (T) -> Unit) {
	var current: T
		get() = read()
		set(value) = write(value)

	val isDefault: Boolean get() = current == default

	fun reset() {
		current = default
	}

	/** The same setting in other terms. */
	fun <R> map(from: (T) -> R, to: (R) -> T) = StoredValue(from(default), { from(current) }, { current = to(it) })
}

internal fun <T : Any> PreferenceStore<*, *>.stored(preference: Preference<T>) =
	StoredValue(preference.defaultValue, { this[preference] }, { this[preference] = it })

internal fun <T : Enum<T>> PreferenceStore<*, *>.storedChoice(preference: Preference<T>) =
	StoredValue(preference.defaultValue, { this[preference] }, { this[preference] = it })
