package app.crackflix.tv.settings

import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.settings.SettingsSectionId
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.HomeSectionType
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences

/** Which rows Home has, and how long a series stays in "Next up". */
internal class HomeSettings(
	private val preferences: UserPreferences,
	private val rows: UserSettingPreferences,
	private val server: ServerSettings,
	private val television: Television,
) : SettingsPart {
	override val id = SettingsSectionId.HomeScreen

	override fun SettingsContent.describe() {
		notice = serverNotice(server)
		group(R.string.crackflix_settings_home_rows) {
			rows.homesections.forEachIndexed { index, preference ->
				choice(
					id = "home-row-$index",
					value = server.choice(preference),
					title = strings[R.string.crackflix_settings_home_row, index + 1],
					options = HomeSectionType.entries,
					isKnown = server.isLoaded,
					canStep = false,
					explain = { section -> Elsewhere[section]?.let { strings[it] } },
				) { strings[it.nameRes] }
			}
		}
		group(R.string.lbl_next_up) {
			choice(
				id = "next-up-days",
				value = preferences.stored(UserPreferences.homeNextUpMaxDays),
				title = strings[R.string.crackflix_settings_next_up_days],
				options = NextUpDays,
				detail = strings[R.string.crackflix_settings_next_up_days_detail],
			) { days -> if (days == 0) strings[R.string.lbl_never] else strings.quantity(R.plurals.days, days) }
		}
		if (television.hasChannels) group(R.string.crackflix_settings_television) {
			val channels = preferences.stored(UserPreferences.tvProviderEnabled)
			toggle(
				"channels",
				StoredValue(channels.default, { channels.current }) {
					channels.current = it
					television.updateChannels()
				},
				R.string.crackflix_settings_channels,
				R.string.crackflix_settings_channels_detail,
			)
		}
	}

	private companion object {
		/** Rows that other apps on the same account show where they are put. Libraries are at the end of Home here, books cannot be read. */
		val Elsewhere = mapOf(
			HomeSectionType.LIBRARY_TILES_SMALL to R.string.crackflix_settings_home_libraries,
			HomeSectionType.LIBRARY_BUTTONS to R.string.crackflix_settings_home_libraries,
			HomeSectionType.RESUME_BOOK to R.string.crackflix_settings_home_books,
		)

		val NextUpDays = listOf(0, 7, 14, 30, 60, 90, 180, 365)
	}
}

/** Shown as long as the settings on the server are not known. */
internal fun SettingsContent.serverNotice(server: ServerSettings): Notice? = if (server.isLoaded || !server.hasFailed) null else Notice(
	NoticeKind.Offline,
	strings[R.string.crackflix_offline_title],
	strings[R.string.crackflix_settings_unavailable_message],
	strings[R.string.crackflix_retry],
)
