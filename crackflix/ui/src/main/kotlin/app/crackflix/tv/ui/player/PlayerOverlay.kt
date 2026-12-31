package app.crackflix.tv.ui.player

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import kotlinx.coroutines.delay
import kotlin.math.abs

/**
 * Everything on top of the video: controls, settings, offers to skip, and the loading, error and end screens. The video itself
 * belongs to the app, which shows it behind this overlay; put it in a `CrackflixWindow` with a transparent background.
 *
 * The overlay is always dark, whatever theme the profile uses.
 *
 * @param controller what is open on top of the video. Keep it to open panels or to pass on keys from outside the overlay.
 */
@Composable
fun PlayerOverlay(
	state: PlayerState,
	timeline: PlayerTimeline,
	actions: PlayerActions,
	modifier: Modifier = Modifier,
	controller: PlayerController = rememberPlayerController(),
) {
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	SideEffect {
		controller.state = state
		controller.timeline = timeline
		controller.actions = actions
		controller.isRtl = isRtl
		controller.onStateChanged()
	}
	PlayerTimers(state, timeline, controller)

	CrackflixTheme(CrackflixTheme.appearance.copy(light = false)) {
		val focus = rememberScreenFocus("transport", "prompt", "screen")
		BackHandler { controller.onBack(isPromptFocused = focus.isActive("prompt") && focus.hasActiveItem) }
		Box(modifier.fillMaxSize().onPreviewKeyEvent(controller::onKeyEvent)) {
			val playing = stringResource(R.string.crackflix_player_playing, state.title)
			FocusScreen(
				focus,
				Modifier.semantics {
					if (controller.isPanelOpen) hideFromAccessibility()
					// Names the surface that has focus while there is nothing on it.
					if (state.isPlayable && !controller.isVisible) contentDescription = playing
				},
			) {
				when {
					state.failure != null -> FailureScreen(state, state.failure, actions)
					state.status == PlayerStatus.Loading -> LoadingScreen(state)
					state.status == PlayerStatus.Ended -> EndScreen(state, timeline, actions)
					else -> PlayerLayers(state, timeline, actions, controller, focus)
				}
			}
			if (state.isPlayable && controller.isPanelOpen) SettingsPanel(state, actions, controller)
		}
		if (state.isAskingToContinue) ContinueDialog(state, actions, controller)
	}
}

/** What floats over a running video. */
@Composable
private fun BoxScope.PlayerLayers(
	state: PlayerState,
	timeline: PlayerTimeline,
	actions: PlayerActions,
	controller: PlayerController,
	focus: ScreenFocus,
) {
	Fade(controller.isVisible) { Shade() }
	if (state.status == PlayerStatus.Buffering) BufferingLine(Modifier.align(Alignment.Center))
	if (state.stats != null) StatsPanel(state.stats, Modifier.align(Alignment.TopStart).padding(start = 56.px, top = 150.px))
	Fade(controller.isVisible) { TopBar(state, actions) }
	Fade(state.isPaused && !controller.isVisible && !state.isAskingToContinue) { PausedLabel() }

	val prompt = controller.prompt
	LaunchedEffect(prompt, controller.isVisible) {
		// A new offer takes focus, and has the keys once the controls are gone. It leaves an open panel and the scrubber alone.
		if (prompt != null && focus.isOwner && !(controller.isVisible && controller.isSeekHeld)) focus.focus("prompt")
	}
	if (prompt != null) {
		PromptCard(prompt, timeline, actions, focus, Modifier.align(Alignment.BottomEnd).padding(end = 56.px, bottom = 266.px))
	}

	val bar = Modifier.align(Alignment.BottomStart).padding(start = 56.px, end = 56.px, bottom = 44.px)
	Fade(controller.isVisible, bar) { ControlBar(state, timeline, actions, controller, focus) }
	Fade(!controller.isVisible && controller.isSeeking, bar) { SeekBar(state, timeline, controller) }
}

/** Darkens the top and bottom edge, so the controls stay readable on a bright picture. */
@Composable
private fun Shade() {
	val player = CrackflixTheme.colors.player
	val shade = remember(player) {
		Brush.verticalGradient(
			0f to player.copy(alpha = .74f),
			.24f to player.copy(alpha = 0f),
			.5f to player.copy(alpha = 0f),
			1f to player.copy(alpha = .88f),
		)
	}
	Box(Modifier.fillMaxSize().background(shade))
}

@Composable
private fun Fade(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	AnimatedVisibility(
		visible,
		modifier,
		enter = fadeIn(tween(CrackflixMotion.FocusEnter, easing = CrackflixMotion.Arrive)),
		exit = fadeOut(tween(CrackflixMotion.FocusExit, easing = CrackflixMotion.Leave)),
	) { content() }
}

/** Everything that happens by itself after a while. */
@Composable
private fun PlayerTimers(state: PlayerState, timeline: PlayerTimeline, controller: PlayerController) {
	LaunchedEffect(state.isPaused, state.isPlayable) {
		if (state.isPlayable && (state.isPaused || state.controlsTimeout == null)) controller.show()
	}

	val hides = controller.isVisible && state.status == PlayerStatus.Ready && !state.isPaused && !controller.isPanelOpen &&
		!controller.isSeekHeld && !state.isAskingToContinue
	LaunchedEffect(hides, controller.inputCount, state.controlsTimeout) {
		if (!hides || state.controlsTimeout == null) return@LaunchedEffect
		delay(state.controlsTimeout)
		controller.hide()
	}

	LaunchedEffect(controller.isSeekHeld, controller.inputCount) {
		if (!controller.isSeekHeld) return@LaunchedEffect
		// The release can get lost when another window takes the keys.
		delay(ReleaseTimeout)
		controller.commitSeek()
	}

	LaunchedEffect(controller.seekCount, controller.isSeekHeld) {
		val target = controller.seekTarget
		if (controller.isSeekHeld || target == null) return@LaunchedEffect
		delay(SeekLinger)
		var waited = SeekLinger
		while (waited < ArrivalTimeout && abs(timeline.position() - target) > ArrivalDistance) {
			delay(ArrivalPoll)
			waited += ArrivalPoll
		}
		controller.finishSeek()
	}
}

private const val ReleaseTimeout = 1_500L

/** How long the target of a seek stays on screen, so it can be read and further presses add to it. */
private const val SeekLinger = 900L
private const val ArrivalTimeout = 3_000L
private const val ArrivalPoll = 100L
private const val ArrivalDistance = 1_500L
