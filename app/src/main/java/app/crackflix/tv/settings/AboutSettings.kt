package app.crackflix.tv.settings

import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsFact
import app.crackflix.tv.ui.settings.SettingsSectionId
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.ServerRepository

/** What this app is, and where it comes from. */
internal class AboutSettings(private val television: Television) : SettingsPart {
	override val id = SettingsSectionId.About

	override fun SettingsContent.describe() {
		group(R.string.crackflix_settings_app) {
			add(
				FactsBlock(
					"app",
					listOf(
						SettingsFact(strings[R.string.crackflix_settings_app_version], television.version),
						SettingsFact(strings[R.string.crackflix_settings_app_build], "${BuildConfig.VERSION_CODE} · ${BuildConfig.BUILD_TYPE}"),
						SettingsFact(strings[R.string.crackflix_settings_app_id], BuildConfig.APPLICATION_ID),
						SettingsFact(strings[R.string.crackflix_settings_app_servers], ServerRepository.minimumServerVersion.toString()),
					),
				),
			)
		}
		group(R.string.crackflix_settings_origin) {
			add(
				FactsBlock(
					"origin",
					listOf(
						SettingsFact(strings[R.string.crackflix_settings_origin_project], "Jellyfin for Android TV"),
						SettingsFact(strings[R.string.crackflix_settings_origin_licence], "GPL-2.0"),
						SettingsFact(strings[R.string.crackflix_settings_origin_fonts], "Rubik, JetBrains Mono · OFL-1.1"),
						SettingsFact(strings[R.string.crackflix_settings_origin_icons], "Lucide · ISC"),
					),
				),
			)
			action(
				SettingsAction.Licences,
				R.string.crackflix_settings_licences,
				strings[R.string.crackflix_settings_licences_detail],
				CrackflixIcons.FileText,
			)
		}
	}
}
