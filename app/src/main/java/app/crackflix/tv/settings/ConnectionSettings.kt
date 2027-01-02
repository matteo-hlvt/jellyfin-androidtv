package app.crackflix.tv.settings

import androidx.annotation.StringRes
import app.crackflix.tv.login.withoutCredentials
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsFact
import org.jellyfin.androidtv.R
import kotlin.time.Duration

/** The same connection table and check button for the media and request servers. */
internal fun SettingsContent.connection(
	id: String,
	name: String,
	address: String,
	@StringRes software: Int,
	version: String?,
	answer: Duration?,
	@StringRes fallback: Int,
	detail: String? = null,
	enabled: Boolean = true,
	check: (suspend () -> Unit)?,
) {
	group(R.string.crackflix_settings_connection) {
		val time = answer?.let { strings[R.string.crackflix_settings_milliseconds, it.inWholeMilliseconds.coerceAtLeast(1)] }
		add(
			FactsBlock(
				id,
				listOfNotNull(
					SettingsFact(strings[R.string.crackflix_settings_server_name], name),
					SettingsFact(strings[R.string.crackflix_settings_server_address], withoutCredentials(address)),
					version?.let { SettingsFact(strings[software], it) },
					SettingsFact(strings[R.string.crackflix_settings_server_answer], time ?: strings[fallback], isGood = time != null),
				),
			),
		)
		if (check != null) action(
			"check-$id",
			R.string.crackflix_settings_check,
			detail = detail,
			icon = CrackflixIcons.Activity,
			button = R.string.crackflix_settings_check_button,
			buttonIcon = CrackflixIcons.RefreshCw,
			enabled = enabled,
			onSelect = check,
		)
	}
}
