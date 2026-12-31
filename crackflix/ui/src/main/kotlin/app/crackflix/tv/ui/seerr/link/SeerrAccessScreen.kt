package app.crackflix.tv.ui.seerr.link

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.BrowsePage
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Takes the place of the Seerr section while requests are not possible: why that is, and what helps. */
@Composable
fun SeerrAccessScreen(title: PageTitle, access: SeerrAccess, actions: SeerrAccessActions, modifier: Modifier = Modifier) {
	BrowsePage(title, modifier, ambient = Ambient.Seerr, hasPill = false) {
		Box(Modifier.fillMaxSize().padding(start = RailWidth.px), contentAlignment = Alignment.Center) {
			if (access is SeerrAccess.Linking) LinkCard(access, actions) else Obstacle(obstacleOf(access, actions))
		}
	}
}

/** A button on the page. The first one is what most people need. */
internal class AccessButton(val id: String, @param:StringRes val label: Int, val run: () -> Unit)

/** The buttons of an access page. There are no tabs to leave through, so Left from the first one goes to the rail. */
@Composable
internal fun AccessButtons(buttons: List<AccessButton>, modifier: Modifier = Modifier) {
	if (buttons.isEmpty()) return
	val host = LocalFocusHost.current
	val group = rememberFocusGroup("content", buttons.map { it.id }, initialKey = buttons.first().id)
	Row(
		modifier.focusGroup(group, FocusLayout.Row) { move -> move == Move.Left && host.focusRail() },
		horizontalArrangement = Arrangement.spacedBy(14.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		buttons.forEachIndexed { index, button ->
			if (index == 0 && button.id != CancelButton) PrimaryButton(stringResource(button.label), group, button.id, onPress = button.run)
			else SecondaryButton(stringResource(button.label), group, button.id, onPress = button.run)
		}
	}
}

/** Stops something that is running, which is never the main thing to do. */
internal const val CancelButton = "cancel"

private class ObstacleLook(
	val icon: CrackflixIcon,
	val title: String,
	val message: String,
	val buttons: List<AccessButton> = emptyList(),
	/** Says that only this section is affected. */
	val mentionsLibrary: Boolean = false,
)

@Composable
private fun Obstacle(look: ObstacleLook) {
	val colors = CrackflixTheme.colors
	Column(
		Modifier.semantics { liveRegion = LiveRegionMode.Polite },
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Box(
			Modifier.size(92.px).background(colors.lift(.06f), CircleShape).border(1.px, colors.lift(.1f), CircleShape),
			contentAlignment = Alignment.Center,
		) {
			Icon(look.icon, 38.px, tint = colors.ink(.62f), strokeWidth = 1.7f)
		}
		Text(
			look.title,
			rubik(600, 34, 1.15, -.014),
			Modifier.padding(top = 28.px).widthIn(max = 900.px),
			maxLines = 2,
			align = TextAlign.Center,
		)
		Text(
			look.message,
			rubik(400, 18, 1.55).copy(lineBreak = LineBreak.Heading),
			Modifier.padding(top = 14.px).widthIn(max = 720.px),
			color = colors.ink(.6f),
			maxLines = 4,
			align = TextAlign.Center,
		)
		if (look.mentionsLibrary) {
			Row(
				Modifier.padding(top = 16.px),
				horizontalArrangement = Arrangement.spacedBy(9.px),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Icon(CrackflixIcons.Check, 17.px, tint = colors.chipGreen.text)
				Text(stringResource(R.string.crackflix_seerr_link_library_works), rubik(400, 16), color = colors.ink(.6f))
			}
		}
		AccessButtons(look.buttons, Modifier.padding(top = 32.px))
	}
}

@Composable
private fun obstacleOf(access: SeerrAccess, actions: SeerrAccessActions): ObstacleLook {
	val checkAgain = AccessButton("check", R.string.crackflix_seerr_link_check_again, actions.onCheckAgain)
	val home = AccessButton("home", R.string.crackflix_seerr_link_home, actions.onNotNow)
	return when (access) {
		SeerrAccess.NotSetUp -> ObstacleLook(
			CrackflixIcons.Unplug,
			stringResource(R.string.crackflix_seerr_link_not_set_up_title),
			stringResource(R.string.crackflix_seerr_link_not_set_up_message),
			listOf(home),
			mentionsLibrary = true,
		)
		SeerrAccess.Away -> ObstacleLook(
			CrackflixIcons.CloudOff,
			stringResource(R.string.crackflix_seerr_link_away_title),
			stringResource(R.string.crackflix_seerr_link_away_message),
			listOf(checkAgain),
		)
		is SeerrAccess.Gated -> ObstacleLook(
			CrackflixIcons.Lock,
			stringResource(
				if (access.hasExpired) R.string.crackflix_seerr_link_expired_title else R.string.crackflix_seerr_link_not_signed_in_title,
			),
			stringResource(
				if (access.hasExpired) R.string.crackflix_seerr_link_expired_message
				else R.string.crackflix_seerr_link_not_signed_in_message,
			),
			listOf(checkAgain),
			mentionsLibrary = true,
		)
		SeerrAccess.Down -> ObstacleLook(
			CrackflixIcons.CloudOff,
			stringResource(R.string.crackflix_seerr_link_down_title),
			stringResource(R.string.crackflix_seerr_link_down_message),
			listOf(checkAgain),
			mentionsLibrary = true,
		)
		is SeerrAccess.WrongServer -> ObstacleLook(
			CrackflixIcons.Server,
			stringResource(R.string.crackflix_seerr_link_wrong_server_title),
			if (access.serverName == null) stringResource(R.string.crackflix_seerr_link_wrong_server_unnamed)
			else stringResource(R.string.crackflix_seerr_link_wrong_server_message, access.serverName),
			listOf(home),
			mentionsLibrary = true,
		)
		SeerrAccess.Unusable -> ObstacleLook(
			CrackflixIcons.Unplug,
			stringResource(R.string.crackflix_seerr_link_unusable_title),
			stringResource(R.string.crackflix_seerr_link_unusable_message),
			listOf(checkAgain),
			mentionsLibrary = true,
		)
		SeerrAccess.Checking, SeerrAccess.Ready, is SeerrAccess.Linking -> ObstacleLook(
			CrackflixIcons.ShieldCheck,
			stringResource(R.string.crackflix_seerr_link_checking_title),
			stringResource(R.string.crackflix_seerr_link_checking_message),
		)
	}
}
