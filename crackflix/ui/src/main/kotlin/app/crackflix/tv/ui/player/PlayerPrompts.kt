package app.crackflix.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.control
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * The offer at the bottom right: skip a part, or play the next episode. While the controls are shown, Down and the direction
 * towards them lead back to the bar; without them those keys never get here.
 */
@Composable
internal fun PromptCard(
	prompt: PlayerPrompt,
	timeline: PlayerTimeline,
	actions: PlayerActions,
	focus: ScreenFocus,
	modifier: Modifier = Modifier,
) {
	val group = rememberFocusGroup("prompt", listOf("action"))
	val container = modifier.focusGroup(group, FocusLayout.Row) { move ->
		(move == Move.Down || move == Move.Left) && (focus.focus("tools") || focus.focus("transport"))
	}
	when (prompt) {
		is PlayerPrompt.Skip -> SkipChip(prompt.segment, group, container) { actions.onSkip(prompt.segment) }
		is PlayerPrompt.Next -> UpNextCard(prompt.upNext, timeline, group, container, actions.onPlayNext)
	}
}

@Composable
private fun SkipChip(segment: PlayerSegment, group: FocusGroup, modifier: Modifier, onPress: () -> Unit) {
	GlassButton(group, modifier.height(76.px), onPress) {
		Row(
			Modifier.padding(start = 27.px, end = 33.px),
			horizontalArrangement = Arrangement.spacedBy(14.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(CrackflixIcons.SkipForward, 24.px, Modifier.mirrored(), strokeWidth = 2.1f)
			Text(stringResource(segment.kind.label), rubik(700, 24, 1, -.012))
		}
	}
}

@Composable
private fun UpNextCard(upNext: UpNext, timeline: PlayerTimeline, group: FocusGroup, modifier: Modifier, onPress: () -> Unit) {
	val label = stringResource(R.string.crackflix_player_up_next)
	// The countdown is left out: it would be read out every second.
	val description = listOfNotNull(label, upNext.number, upNext.title).joinToString()
	GlassButton(group, modifier.semantics { contentDescription = description }, onPress) {
		Row(
			Modifier.padding(start = if (upNext.art != null) 15.px else 31.px, top = 15.px, end = 31.px, bottom = 15.px).clearAndSetSemantics {},
			horizontalArrangement = Arrangement.spacedBy(22.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (upNext.art != null) Artwork(upNext.art, Modifier.size(150.px, 86.px).clip(RoundedCornerShape(12.px)))
			Column(verticalArrangement = Arrangement.spacedBy(12.px)) {
				UpNextKicker(upNext, timeline)
				Text(upNext.title, rubik(700, 26, 1, -.012), Modifier.widthIn(max = 520.px))
			}
		}
	}
}

/** "UP NEXT · E10 · IN 12 SEC" */
@Composable
internal fun UpNextKicker(upNext: UpNext, timeline: PlayerTimeline, modifier: Modifier = Modifier) {
	val countdown = timeline.upNextIn()?.let { stringResource(R.string.crackflix_player_up_next_in, it) }
	val parts = listOfNotNull(stringResource(R.string.crackflix_player_up_next), upNext.number, countdown)
	Text(parts.joinToString(" · ").uppercase(), mono(500, 16, 1, .16), modifier, color = CrackflixTheme.colors.ink(.62f))
}

/** A translucent button that floats directly on the video. */
@Composable
private fun GlassButton(group: FocusGroup, modifier: Modifier, onPress: () -> Unit, content: @Composable () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused("action")
	val shape = RoundedCornerShape(18.px)
	Box(
		modifier
			.semantics { liveRegion = LiveRegionMode.Polite }
			.control(group, "action", enabled = true, onPress)
			.dropShadow(shape, cssShadow(y = 26, blur = 70, color = colors.shadow.copy(alpha = .5f)))
			.focusRing(rememberFocusTransition(focused), shape, 18.px, FocusGlow.Card)
			.background(colors.ground(.66f), shape)
			.background(colors.ink(if (focused) .16f else .09f), shape)
			.border(1.px, colors.lift(.16f), shape),
		contentAlignment = Alignment.CenterStart,
	) {
		content()
	}
}
