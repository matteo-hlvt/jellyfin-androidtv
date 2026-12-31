package app.crackflix.tv.search

import app.crackflix.tv.profile.ProfileRepository

/** What the profile that is signed in searched for. */
interface RecentSearches {
	/** The latest first. */
	val all: List<String>

	fun remember(query: String)

	fun clear()
}

class ProfileRecentSearches(private val profiles: ProfileRepository) : RecentSearches {
	override val all get() = profiles.preferences?.recentSearches.orEmpty()

	override fun remember(query: String) {
		profiles.preferences?.remember(query)
	}

	override fun clear() {
		profiles.preferences?.recentSearches = emptyList()
	}
}
