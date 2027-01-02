package app.crackflix.tv.ui.settings

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** A new version is available. Only offer installation once the download has been verified. */
@Composable
fun UpdateDialog(version: String, onLater: () -> Unit, onView: () -> Unit, onInstall: (() -> Unit)?) {
	val ready = onInstall != null
	val title = stringResource(R.string.crackflix_settings_update_version, version)
	Dialog(title, onLater, entry = "update-notice") {
		val status = if (ready) R.string.crackflix_settings_update_ready else R.string.crackflix_settings_update_available
		val detail = if (ready) R.string.crackflix_settings_update_ready_detail else R.string.crackflix_settings_update_available_detail
		TintedChip(
			stringResource(status).uppercase(),
			if (ready) ChipTone.Green else ChipTone.Cyan,
			icon = if (ready) CrackflixIcons.CircleCheck else CrackflixIcons.CircleArrowUp,
		)
		Text(title, rubik(600, 34, 1.15, -.014), Modifier.padding(top = 18.px).semantics { heading() })
		Text(
			stringResource(detail),
			rubik(400, 18, 1.55),
			Modifier.padding(top = 14.px, bottom = 10.px),
			color = CrackflixTheme.colors.ink(.7f),
			maxLines = 3,
		)
		// A Select meant for the previous page must never start installation.
		val group = rememberFocusGroup("update-notice", listOfNotNull("later", "view", "install".takeIf { ready }))
		DialogFooter(group) {
			SecondaryButton(stringResource(R.string.crackflix_settings_update_later), group, "later", onPress = onLater)
			val view = stringResource(R.string.crackflix_settings_update_view)
			if (onInstall != null) {
				SecondaryButton(view, group, "view", onPress = onView)
				PrimaryButton(stringResource(R.string.crackflix_settings_update_install), group, "install", onPress = onInstall)
			} else {
				PrimaryButton(view, group, "view", onPress = onView)
			}
		}
	}
}
