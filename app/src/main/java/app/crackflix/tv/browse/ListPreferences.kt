package app.crackflix.tv.browse

import app.crackflix.tv.profile.ProfilePreferences
import app.crackflix.tv.profile.ProfileRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/** How the profile that is signed in likes its lists. */
interface ListPreferences {
	val postersPerRow: Flow<Int>

	fun setPostersPerRow(count: Int)

	/** The [Sorting.key] of the order picked for [list], or null while the profile has not picked any. */
	fun sortingOf(list: String): String?

	fun setSorting(list: String, sorting: String)
}

class ProfileListPreferences(private val profiles: ProfileRepository) : ListPreferences {
	override val postersPerRow = profiles.appearance.map { it.postersPerRow }.distinctUntilChanged()

	override fun setPostersPerRow(count: Int) {
		profiles.preferences?.set(ProfilePreferences.postersPerRow, count)
	}

	override fun sortingOf(list: String) = profiles.preferences?.sortingOf(list)

	override fun setSorting(list: String, sorting: String) {
		profiles.preferences?.setSorting(list, sorting)
	}
}
