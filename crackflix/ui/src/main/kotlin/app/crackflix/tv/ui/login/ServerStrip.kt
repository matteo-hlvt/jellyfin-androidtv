package app.crackflix.tv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.control
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Id of the focus group of the [ServerStrip]. */
internal const val ServerStripGroup = "server"

/**
 * The server in use, in the top end corner, with the button to pick another one.
 *
 * @param onDown moves focus into the page below.
 */
@Composable
internal fun BoxScope.ServerStrip(server: ServerBadge, onChange: () -> Unit, onDown: () -> Boolean) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(18.px)
	val group = rememberFocusGroup(ServerStripGroup, listOf("change"))
	Row(
		Modifier
			.align(Alignment.TopEnd)
			.padding(top = 64.px, end = 120.px)
			.height(74.px)
			.focusGroup(group, FocusLayout.Row) { it == Move.Down && onDown() }
			.background(colors.ground(.62f), shape)
			.border(1.px, colors.lift(.13f), shape)
			.padding(horizontal = 18.px),
		horizontalArrangement = Arrangement.spacedBy(18.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Row(
			Modifier.semantics(mergeDescendants = true) {},
			horizontalArrangement = Arrangement.spacedBy(18.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			StatusDisc(server.status)
			Column(verticalArrangement = Arrangement.spacedBy(8.px)) {
				Text(stringResource(R.string.crackflix_login_server_kicker).uppercase(), mono(500, 10, 1, .14), color = colors.ink(.45f))
				Row(horizontalArrangement = Arrangement.spacedBy(10.px), verticalAlignment = Alignment.CenterVertically) {
					Text(server.name, rubik(500, 17), Modifier.widthIn(max = 260.px))
					if (server.host != null) {
						Text(server.host, mono(400, 13), Modifier.widthIn(max = 260.px), color = colors.ink(.45f))
					}
				}
			}
			ServerStatusChip(server.status)
		}
		Box(Modifier.width(1.px).height(36.px).background(colors.lift(.14f)))
		ChangeButton(group, onChange)
	}
}

@Composable
private fun StatusDisc(status: ServerStatus) {
	val colors = CrackflixTheme.colors
	val (fill, tint, icon) = when (status) {
		is ServerStatus.Online -> Triple(CrackflixPalette.Green, CrackflixPalette.OnGreen, CrackflixIcons.Check)
		ServerStatus.Offline -> Triple(CrackflixPalette.Red, CrackflixPalette.OnPink, CrackflixIcons.X)
		ServerStatus.Unknown -> Triple(colors.lift(.12f), colors.ink(.7f), CrackflixIcons.Server)
	}
	Box(Modifier.size(34.px).background(fill, CircleShape), contentAlignment = Alignment.Center) {
		Icon(icon, 18.px, tint = tint, strokeWidth = if (status == ServerStatus.Unknown) 2f else 3f)
	}
}

/** Whether a server answers, and how fast. Nothing while that is unknown. */
@Composable
internal fun ServerStatusChip(status: ServerStatus, modifier: Modifier = Modifier) {
	val label = when (status) {
		ServerStatus.Unknown -> return
		ServerStatus.Offline -> stringResource(R.string.crackflix_login_server_offline)
		is ServerStatus.Online ->
			if (status.latencyMillis == null) stringResource(R.string.crackflix_login_server_online)
			else stringResource(R.string.crackflix_login_server_online_latency, status.latencyMillis)
	}
	TintedChip(
		label.uppercase(),
		if (status == ServerStatus.Offline) ChipTone.Red else ChipTone.Green,
		modifier,
		height = 25,
		style = mono(500, 11, 1, .08),
	)
}

@Composable
private fun ChangeButton(group: FocusGroup, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused("change")
	val shape = RoundedCornerShape(12.px)
	val description = stringResource(R.string.crackflix_login_server_change_description)
	Row(
		Modifier
			.height(44.px)
			.control(group, "change", enabled = true, onPress)
			.semantics { contentDescription = description }
			.focusRing(rememberFocusTransition(focused), shape, 12.px)
			.background(colors.lift(if (focused) .18f else .09f), shape)
			.border(1.px, colors.lift(.12f), shape)
			.padding(horizontal = 17.px),
		horizontalArrangement = Arrangement.spacedBy(9.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(CrackflixIcons.Repeat, 16.px)
		Text(stringResource(R.string.crackflix_login_server_change), rubik(500, 15), Modifier.clearAndSetSemantics {})
	}
}
