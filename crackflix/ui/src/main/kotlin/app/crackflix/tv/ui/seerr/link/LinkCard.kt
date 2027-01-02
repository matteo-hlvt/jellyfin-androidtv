package app.crackflix.tv.ui.seerr.link

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.GlassPanel
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.focus.LocalScreenFocus
import app.crackflix.tv.ui.focus.readFirst
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.shell.ProfilePicture
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * Connects a profile to its account in Seerr. The profile stays in view at the end of the card and the card keeps its size, so
 * only the words change while it works.
 */
@Composable
internal fun LinkCard(access: SeerrAccess.Linking, actions: SeerrAccessActions, modifier: Modifier = Modifier) {
	// The page can already be visible while the rail has focus. Start the reading time on entry.
	val question = if (LocalScreenFocus.current?.isOwner == true) access::class to access.profile else null
	GlassPanel(modifier.readFirst(question).size(900.px, 420.px), radius = 26) {
		Row(Modifier.padding(45.px), Arrangement.spacedBy(44.px)) {
			Column(Modifier.weight(1f).fillMaxHeight().semantics { liveRegion = LiveRegionMode.Polite }) {
				TintedChip(
					stringResource(R.string.crackflix_seerr_link_kicker).uppercase(),
					ChipTone.Violet,
					Modifier.padding(bottom = 20.px),
					height = 30,
					padding = 13,
					style = mono(500, 11, 1, .14),
					icon = CrackflixIcons.Link,
				)
				LinkText(access)
				Spacer(Modifier.weight(1f))
				AccessButtons(buttonsOf(access, actions))
			}
			ProfileTile(access)
		}
	}
}

private fun buttonsOf(access: SeerrAccess.Linking, actions: SeerrAccessActions): List<AccessButton> {
	val notNow = AccessButton("later", R.string.crackflix_seerr_link_not_now, actions.onNotNow)
	fun connect(label: Int) = AccessButton("connect", label, actions.onConnect)
	return when (access) {
		is SeerrAccess.NotLinked -> listOf(connect(R.string.crackflix_seerr_link_connect), notNow)
		is SeerrAccess.InProgress -> listOf(AccessButton(CancelButton, R.string.crackflix_seerr_link_cancel, actions.onCancel))
		is SeerrAccess.Linked -> listOf(AccessButton("continue", R.string.crackflix_seerr_link_continue, actions.onContinue))
		is SeerrAccess.Failed -> listOf(connect(R.string.crackflix_seerr_link_try_again), notNow)
		is SeerrAccess.Mismatch -> listOf(connect(R.string.crackflix_seerr_link_reconnect), notNow)
	}
}

@Composable
private fun ColumnScope.LinkText(access: SeerrAccess.Linking) {
	val name = access.profile.badge.name
	when (access) {
		is SeerrAccess.NotLinked -> {
			Title(stringResource(R.string.crackflix_seerr_link_link_title))
			Message(stringResource(R.string.crackflix_seerr_link_link_message, name), emphasis = name)
			if (access.hasProfileChanged) Remark(stringResource(R.string.crackflix_seerr_link_profile_changed))
			else if (access.hasEnded) Remark(stringResource(R.string.crackflix_seerr_link_ended))
		}
		is SeerrAccess.InProgress -> {
			Title(stringResource(R.string.crackflix_seerr_link_linking_title, name), maxLines = 1)
			LinkStep.entries.forEach { StepRow(it, access.step, Modifier.padding(top = if (it.ordinal == 0) 22.px else 14.px)) }
		}
		is SeerrAccess.Linked -> {
			Title(stringResource(R.string.crackflix_seerr_link_linked_title, name))
			Message(stringResource(R.string.crackflix_seerr_link_linked_message))
		}
		is SeerrAccess.Failed -> {
			Title(stringResource(R.string.crackflix_seerr_link_failed_title, name))
			Message(access.reason ?: stringResource(R.string.crackflix_seerr_link_failed_message))
		}
		is SeerrAccess.Mismatch -> {
			Title(stringResource(R.string.crackflix_seerr_link_mismatch_title))
			Message(stringResource(R.string.crackflix_seerr_link_mismatch_message, name), emphasis = name)
		}
	}
}

@Composable
private fun Title(text: String, maxLines: Int = 2) {
	Text(text, rubik(600, 34, 1.15, -.014), Modifier.semantics { heading() }, maxLines = maxLines)
}

/** The first occurrence of [emphasis] stands out: whose name requests are in matters most here. */
@Composable
private fun Message(text: String, emphasis: String? = null) {
	val colors = CrackflixTheme.colors
	val start = if (emphasis.isNullOrEmpty()) -1 else text.indexOf(emphasis)
	val styled = buildAnnotatedString {
		append(text)
		if (emphasis != null && start >= 0) addStyle(SpanStyle(color = colors.ink(.92f)), start, start + emphasis.length)
	}
	Text(styled, rubik(400, 18, 1.5), Modifier.padding(top = 12.px), color = colors.ink(.6f), maxLines = 4)
}

@Composable
private fun Remark(text: String) {
	val color = CrackflixTheme.colors.chipAmber.text
	Row(Modifier.padding(top = 18.px), Arrangement.spacedBy(9.px), Alignment.CenterVertically) {
		Icon(CrackflixIcons.Info, 17.px, tint = color)
		Text(text, rubik(400, 16, 1.3), color = color, maxLines = 2)
	}
}

/** One step with its mark: done, in progress or still to come. */
@Composable
private fun StepRow(step: LinkStep, current: LinkStep, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val isDone = step < current
	val isCurrent = step == current
	val state = stringResource(
		when {
			isDone -> R.string.crackflix_seerr_link_step_done
			isCurrent -> R.string.crackflix_seerr_link_step_current
			else -> R.string.crackflix_seerr_link_step_waiting
		},
	)
	Row(modifier.semantics(mergeDescendants = true) { stateDescription = state }, Arrangement.spacedBy(14.px), Alignment.CenterVertically) {
		Box(
			Modifier
				.size(28.px)
				.then(
					when {
						isDone -> Modifier.background(CrackflixPalette.Green, CircleShape)
						isCurrent -> Modifier.background(CrackflixPalette.Cyan, CircleShape)
						else -> Modifier.background(colors.lift(.07f), CircleShape).border(1.px, colors.lift(.14f), CircleShape)
					},
				),
			contentAlignment = Alignment.Center,
		) {
			if (isDone) Icon(CrackflixIcons.Check, 15.px, tint = CrackflixPalette.OnGreen, strokeWidth = 3f)
			if (isCurrent) Icon(CrackflixIcons.Ellipsis, 16.px, tint = CrackflixPalette.OnCyan, strokeWidth = 3f)
		}
		Text(
			stringResource(step.label),
			rubik(if (isCurrent) 500 else 400, 18),
			color = colors.ink(if (isCurrent) 1f else if (isDone) .7f else .44f),
		)
	}
}

/** Who will be connected, and how that went. */
@Composable
private fun ProfileTile(access: SeerrAccess.Linking) {
	val colors = CrackflixTheme.colors
	val profile = access.profile
	val description = listOfNotNull(profile.badge.name, profile.serverName).joinToString()
	GlassPanel(Modifier.size(260.px, 330.px).clearAndSetSemantics { contentDescription = description }, radius = 22) {
		Column(
			Modifier.weight(1f).padding(horizontal = 20.px).align(Alignment.CenterHorizontally),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.Center,
		) {
			Box {
				ProfilePicture(profile.badge, Modifier.size(136.px), textSize = 52f)
				when (access) {
					is SeerrAccess.Linked -> OutcomeBadge(CrackflixIcons.Check, CrackflixPalette.Green, CrackflixPalette.OnGreen)
					is SeerrAccess.Failed -> OutcomeBadge(CrackflixIcons.X, CrackflixPalette.Red, CrackflixPalette.OnPink)
					is SeerrAccess.Mismatch -> OutcomeBadge(CrackflixIcons.UserX, CrackflixPalette.Amber, CrackflixPalette.OnCyan)
					else -> Unit
				}
			}
			Text(profile.badge.name, rubik(600, 24, 1.2), Modifier.padding(top = 20.px), align = TextAlign.Center)
			if (profile.serverName != null) {
				Text(
					profile.serverName,
					mono(400, 13, 1.3, .06),
					Modifier.padding(top = 8.px),
					color = colors.ink(.44f),
					align = TextAlign.Center,
				)
			}
		}
	}
}

/** The mark on the corner of the picture, cut out of the card around it. */
@Composable
private fun BoxScope.OutcomeBadge(icon: CrackflixIcon, fill: Color, onFill: Color) {
	Box(
		Modifier
			.align(Alignment.BottomEnd)
			.offset(2.px, 2.px)
			.size(44.px)
			.background(CrackflixTheme.colors.ground, CircleShape)
			.padding(4.px)
			.background(fill, CircleShape),
		contentAlignment = Alignment.Center,
	) {
		Icon(icon, 20.px, tint = onFill, strokeWidth = 2.6f)
	}
}
