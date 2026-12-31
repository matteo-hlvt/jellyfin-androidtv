package app.crackflix.tv.ui.player

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.icon
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlinx.coroutines.delay

/** What is about to play, until the first picture is there. */
@Composable
internal fun BoxScope.LoadingScreen(state: PlayerState) {
	val loading = stringResource(R.string.crackflix_player_loading)
	Ground(state.backdrop)
	Column(
		Modifier.align(Alignment.Center).semantics {
			liveRegion = LiveRegionMode.Polite
			contentDescription = loading
		},
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		if (state.logo != null) {
			LogoArtwork(state.logo, Modifier.size(520.px, 146.px), Alignment.Center, state.title) { LoadingTitle(state.title) }
		} else {
			LoadingTitle(state.title)
		}
		if (state.subtitle != null) {
			Text(state.subtitle, mono(400, 17, 1, .08), Modifier.padding(top = 20.px), color = CrackflixTheme.colors.ink(.55f))
		}
		PulseLine(Modifier.padding(top = 44.px))
	}
}

@Composable
private fun LoadingTitle(title: String) {
	Text(title, rubik(700, 48, 1.1, -.02), Modifier.widthIn(max = 1_200.px), maxLines = 2, align = TextAlign.Center)
}

/** The dark ground of the screens that cover the video. */
@Composable
private fun Ground(backdrop: Art?) {
	val player = CrackflixTheme.colors.player
	Box(Modifier.fillMaxSize().background(player)) {
		if (backdrop != null) {
			Artwork(backdrop, Modifier.fillMaxSize())
			Box(Modifier.fillMaxSize().background(player.copy(alpha = .8f)))
		}
	}
}

/** A light that runs along a thin line. The only sign of waiting in the player: calm enough to sit in the middle of a picture. */
@Composable
private fun PulseLine(modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val accent = CrackflixTheme.appearance.accent.progress
	val still = CrackflixTheme.appearance.reduceMotion
	val phase by rememberInfiniteTransition(label = "pulse").animateFloat(
		0f,
		1f,
		infiniteRepeatable(tween(PulseTime, easing = LinearEasing), if (still) RepeatMode.Reverse else RepeatMode.Restart),
		label = "phase",
	)
	Canvas(modifier.size(260.px, 4.px).clip(CircleShape)) {
		drawRect(colors.lift(.16f))
		if (still) {
			drawRect(accent, alpha = .35f + .65f * phase)
		} else {
			val light = size.width * .45f
			val start = -light + (size.width + light) * phase
			inset(start, 0f, size.width - start - light, 0f) { drawRoundRect(accent, cornerRadius = CornerRadius(size.height / 2)) }
		}
	}
}

private const val PulseTime = 1_400

/** Playback stalled. It appears after a moment, so a short hiccup after seeking stays unnoticed. */
@Composable
internal fun BufferingLine(modifier: Modifier = Modifier) {
	val description = stringResource(R.string.crackflix_player_buffering)
	var isShown by remember { mutableStateOf(false) }
	LaunchedEffect(Unit) {
		delay(BufferingDelay)
		isShown = true
	}
	if (isShown) {
		Box(
			modifier
				.background(CrackflixTheme.colors.ground(.5f), CircleShape)
				.padding(horizontal = 26.px, vertical = 20.px)
				.semantics { contentDescription = description },
		) { PulseLine() }
	}
}

private const val BufferingDelay = 500L

/** Says why the picture stands still after the controls are gone. */
@Composable
internal fun PausedLabel() {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(14.px)
	Row(
		Modifier
			.padding(start = 56.px, top = 48.px)
			.background(colors.ground(.66f), shape)
			.border(1.px, colors.lift(.12f), shape)
			.padding(horizontal = 18.px, vertical = 15.px),
		horizontalArrangement = Arrangement.spacedBy(11.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(CrackflixIcons.Pause, 20.px, tint = colors.ink(.8f), filled = true)
		Text(stringResource(R.string.crackflix_player_paused), rubik(500, 18), color = colors.ink(.86f))
	}
}

/** Playback failed. */
@Composable
internal fun BoxScope.FailureScreen(state: PlayerState, failure: Notice, actions: PlayerActions) {
	val colors = CrackflixTheme.colors
	Ground(state.backdrop)
	Column(
		Modifier.align(Alignment.Center).semantics { liveRegion = LiveRegionMode.Assertive },
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Text(
			listOfNotNull(state.title, state.subtitle).joinToString(" · ").uppercase(),
			mono(400, 15, 1, .1),
			Modifier.padding(bottom = 30.px).widthIn(max = 1_100.px),
			color = colors.ink(.5f),
		)
		Box(
			Modifier.size(92.px).background(colors.lift(.06f), CircleShape).border(1.px, colors.lift(.1f), CircleShape),
			contentAlignment = Alignment.Center,
		) {
			Icon(failure.kind.icon, 38.px, tint = colors.ink(.62f), strokeWidth = 1.7f)
		}
		Text(
			failure.title,
			rubik(600, 34, 1.15, -.014),
			Modifier.padding(top = 28.px).widthIn(max = 900.px),
			maxLines = 2,
			align = TextAlign.Center,
		)
		if (failure.message != null) {
			Text(
				failure.message,
				rubik(400, 18, 1.55),
				Modifier.padding(top = 14.px).widthIn(max = 720.px),
				color = colors.ink(.6f),
				maxLines = 5,
				align = TextAlign.Center,
			)
		}
		val group = rememberFocusGroup("screen", listOfNotNull("retry".takeIf { failure.action != null }, "leave"))
		Row(Modifier.padding(top = 32.px).focusGroup(group, FocusLayout.Row), Arrangement.spacedBy(14.px), Alignment.CenterVertically) {
			if (failure.action != null) {
				PrimaryButton(failure.action, group, "retry", icon = CrackflixIcons.RefreshCw, onPress = actions.onRetry)
			}
			SecondaryButton(stringResource(R.string.crackflix_player_leave), group, "leave", onPress = actions.onLeave)
		}
	}
}

/** Playback is over: offers the next episode, or says that this was all. */
@Composable
internal fun BoxScope.EndScreen(state: PlayerState, timeline: PlayerTimeline, actions: PlayerActions) {
	val next = state.upNext
	val colors = CrackflixTheme.colors
	val group = rememberFocusGroup("screen", listOfNotNull("next".takeIf { next != null }, "restart", "leave"))
	val buttons = @Composable {
		Row(Modifier.padding(top = 36.px).focusGroup(group, FocusLayout.Row), Arrangement.spacedBy(14.px), Alignment.CenterVertically) {
			val again = stringResource(R.string.crackflix_player_play_again)
			if (next != null) {
				PrimaryButton(
					stringResource(R.string.crackflix_player_play_next),
					group,
					"next",
					icon = CrackflixIcons.Play,
					isIconFilled = true,
					onPress = actions.onPlayNext,
				)
				SecondaryButton(again, group, "restart", icon = CrackflixIcons.RotateCcw, onPress = actions.onRestart)
			} else {
				PrimaryButton(again, group, "restart", icon = CrackflixIcons.RotateCcw, onPress = actions.onRestart)
			}
			SecondaryButton(stringResource(R.string.crackflix_player_leave), group, "leave", onPress = actions.onLeave)
		}
	}
	Ground(state.backdrop)
	if (next != null) {
		Row(Modifier.align(Alignment.Center), Arrangement.spacedBy(64.px), Alignment.CenterVertically) {
			if (next.art != null) Artwork(next.art, Modifier.size(640.px, 360.px).clip(RoundedCornerShape(20.px)))
			Column(Modifier.widthIn(max = 760.px)) {
				UpNextKicker(next, timeline)
				Text(next.title, rubik(700, 52, 1.08, -.022), Modifier.padding(top = 18.px), maxLines = 2)
				if (next.overview != null) {
					Text(next.overview, rubik(400, 19, 1.6), Modifier.padding(top = 18.px), color = colors.ink(.66f), maxLines = 3)
				}
				buttons()
			}
		}
	} else {
		Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
			Text(
				listOfNotNull(state.title, state.subtitle).joinToString(" · ").uppercase(),
				mono(400, 15, 1, .1),
				Modifier.widthIn(max = 1_100.px),
				color = colors.ink(.5f),
			)
			Text(stringResource(R.string.crackflix_player_ended), rubik(600, 40, 1.15, -.014), Modifier.padding(top = 22.px))
			buttons()
		}
	}
}

/** Asks whether to go on after a long time without input. Any answer but stopping shows that somebody is there. */
@Composable
internal fun ContinueDialog(state: PlayerState, actions: PlayerActions, controller: PlayerController) {
	val question = stringResource(R.string.crackflix_player_still_watching)
	Dialog(question, onDismiss = actions.onContinue, Modifier.onPreviewKeyEvent(controller::onKeyEvent), entry = "answers") {
		Text(question, rubik(600, 30, 1.1, -.014))
		Text(
			listOfNotNull(state.title, state.subtitle).joinToString(" · "),
			rubik(400, 18, 1.4),
			Modifier.padding(top = 12.px, bottom = 28.px),
			color = CrackflixTheme.colors.ink(.6f),
		)
		val group = rememberFocusGroup("answers", listOf("continue", "stop"))
		Row(Modifier.padding(bottom = 6.px).focusGroup(group, FocusLayout.Row), Arrangement.spacedBy(14.px), Alignment.CenterVertically) {
			PrimaryButton(
				stringResource(R.string.crackflix_player_keep_watching),
				group,
				"continue",
				icon = CrackflixIcons.Play,
				isIconFilled = true,
				onPress = actions.onContinue,
			)
			SecondaryButton(stringResource(R.string.crackflix_player_stop), group, "stop", onPress = actions.onStop)
		}
	}
}
