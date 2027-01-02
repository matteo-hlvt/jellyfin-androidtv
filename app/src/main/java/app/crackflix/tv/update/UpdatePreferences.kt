package app.crackflix.tv.update

import android.content.Context
import org.jellyfin.preference.booleanPreference
import org.jellyfin.preference.intPreference
import org.jellyfin.preference.longPreference
import org.jellyfin.preference.store.SharedPreferenceStore

/** What this television remembers about updates. */
class UpdatePreferences(context: Context) : SharedPreferenceStore(
	sharedPreferences = context.getSharedPreferences("crackflix_updates", Context.MODE_PRIVATE),
) {
	companion object {
		/** Whether a new version is downloaded without being asked for. */
		val automatic = booleanPreference("automatic", true)

		/** Code of the version nobody wants to hear about again. */
		val skipped = intPreference("skipped", 0)

		/** A reminder is deferred for this version only. */
		val deferred = intPreference("deferred", 0)
		val deferredAt = longPreference("deferredAt", 0L)

		/** When the server last said which version is the newest, in milliseconds since 1970. */
		val checked = longPreference("checked", 0L)
	}
}
