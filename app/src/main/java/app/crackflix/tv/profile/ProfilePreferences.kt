package app.crackflix.tv.profile

import android.content.Context
import android.content.SharedPreferences
import app.crackflix.tv.ui.calendar.CalendarView
import app.crackflix.tv.ui.theme.CrackflixAccent
import app.crackflix.tv.ui.theme.CrackflixAppearance
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import org.jellyfin.preference.booleanPreference
import org.jellyfin.preference.enumPreference
import org.jellyfin.preference.intPreference
import org.jellyfin.preference.store.SharedPreferenceStore
import org.jellyfin.preference.stringPreference
import java.util.UUID

/** What one profile chose in this app. It stays on this television and is kept apart from every other profile. */
class ProfilePreferences(preferences: SharedPreferences) : SharedPreferenceStore(preferences) {
	constructor(context: Context, user: UUID) : this(context.getSharedPreferences("crackflix_profile_$user", Context.MODE_PRIVATE))

	/** Emits now and after every change. */
	val changes: Flow<ProfilePreferences> = callbackFlow {
		val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(this@ProfilePreferences) }
		sharedPreferences.registerOnSharedPreferenceChangeListener(listener)
		send(this@ProfilePreferences)
		awaitClose { sharedPreferences.unregisterOnSharedPreferenceChangeListener(listener) }
	}.conflate()

	val appearance: CrackflixAppearance
		get() = CrackflixAppearance(
			light = get(isLight),
			accent = get(accent),
			ambientLight = get(ambientLight),
			watchedIndicators = get(watchedIndicators),
			reduceMotion = get(reduceMotion),
			postersPerRow = get(postersPerRow).coerceIn(PostersPerRow),
		)

	/** What this profile searched for, most recent first. */
	var recentSearches: List<String>
		get() = try {
			Json.decodeFromString(get(searches))
		} catch (_: SerializationException) {
			emptyList()
		}
		set(value) = set(searches, Json.encodeToString(value.take(MaxRecentSearches)))

	/** Puts [query] in front of [recentSearches]. A search that differs only in case replaces the earlier one. */
	fun remember(query: String) {
		val text = query.trim()
		if (text.isNotEmpty()) recentSearches = listOf(text) + recentSearches.filterNot { it.equals(text, ignoreCase = true) }
	}

	/** The order this profile picked for a list, or null while it has not picked any. */
	fun sortingOf(list: String): String? = get(sorting(list)).ifEmpty { null }

	fun setSorting(list: String, value: String) = set(sorting(list), value)

	/** The view the calendar opens in. */
	var calendarView: CalendarView
		get() = get(calendarViewPreference)
		set(value) = set(calendarViewPreference, value)

	/** What the profile has hidden on the calendar, by name. */
	var hiddenOnCalendar: Set<String>
		get() = get(hiddenPreference).split(',').filterTo(LinkedHashSet()) { it.isNotEmpty() }
		set(value) = set(hiddenPreference, value.joinToString(","))

	companion object {
		val isLight = booleanPreference("light_theme", false)
		val accent = enumPreference("accent", CrackflixAccent.Aurora)
		val ambientLight = booleanPreference("ambient_light", true)
		val watchedIndicators = booleanPreference("watched_indicators", true)
		val reduceMotion = booleanPreference("reduce_motion", false)
		val postersPerRow = intPreference("posters_per_row", 8)
		private val searches = stringPreference("recent_searches", "[]")
		private val calendarViewPreference = enumPreference("calendar_view", CalendarView.Week)
		private val hiddenPreference = stringPreference("calendar_hidden", "")
		private fun sorting(list: String) = stringPreference("sorting_$list", "")

		/** The numbers of posters per row the grids are designed for. */
		val PostersPerRow = 6..10

		private const val MaxRecentSearches = 8
	}
}
