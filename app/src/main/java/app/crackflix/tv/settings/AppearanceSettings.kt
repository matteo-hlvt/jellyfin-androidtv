package app.crackflix.tv.settings

import app.crackflix.tv.profile.ProfilePreferences
import app.crackflix.tv.profile.ProfilePreferences.Companion.PostersPerRow
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.AccentBlock
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.ThemeBlock
import org.jellyfin.androidtv.R

/** How the app looks for this profile, on this television. */
internal class AppearanceSettings(private val profile: () -> ProfilePreferences?) : SettingsPart {
	override val id = SettingsSectionId.Appearance

	override fun SettingsContent.describe() {
		val preferences = profile() ?: return
		group(R.string.crackflix_settings_theme) {
			add(ThemeBlock("theme", preferences[ProfilePreferences.isLight]))
		}
		group(R.string.crackflix_settings_accent) {
			add(AccentBlock("accent", preferences[ProfilePreferences.accent]))
		}
		group(null) {
			toggle(
				"ambient-light",
				preferences.stored(ProfilePreferences.ambientLight),
				R.string.crackflix_settings_ambient_light,
				R.string.crackflix_settings_ambient_light_detail,
			)
			toggle(
				"watched-indicators",
				preferences.stored(ProfilePreferences.watchedIndicators),
				R.string.crackflix_settings_unwatched,
				R.string.crackflix_settings_unwatched_detail,
			)
			toggle(
				"reduce-motion",
				preferences.stored(ProfilePreferences.reduceMotion),
				R.string.crackflix_settings_reduce_motion,
				R.string.crackflix_settings_reduce_motion_detail,
			)
			val posters = preferences.stored(ProfilePreferences.postersPerRow)
			slider(
				id = "posters-per-row",
				value = posters,
				title = strings[R.string.crackflix_settings_poster_size],
				steps = PostersPerRow.toList(),
				detail = strings[R.string.crackflix_settings_poster_size_detail, posters.current],
				startIcon = CrackflixIcons.Grid2x2,
				endIcon = CrackflixIcons.LayoutGrid,
			)
		}
	}
}
