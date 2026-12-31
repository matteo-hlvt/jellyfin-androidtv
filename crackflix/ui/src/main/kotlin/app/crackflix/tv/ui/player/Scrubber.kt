package app.crackflix.tv.ui.player

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import kotlin.math.roundToInt

/** "4:05" or "1:04:05". */
internal fun formatTime(millis: Long): String {
	val seconds = millis.coerceAtLeast(0) / 1_000
	val hours = seconds / 3_600
	val minutes = seconds / 60 % 60
	val rest = (seconds % 60).toString().padStart(2, '0')
	return if (hours > 0) "$hours:${minutes.toString().padStart(2, '0')}:$rest" else "$minutes:$rest"
}

/**
 * Elapsed time, scrubber and remaining time.
 *
 * @param group makes the scrubber a focus region of its own. Null shows it without focus.
 */
@Composable
internal fun ScrubberRow(
	state: PlayerState,
	timeline: PlayerTimeline,
	controller: PlayerController,
	group: FocusGroup? = null,
	onExit: (Move) -> Boolean = { false },
) {
	val colors = CrackflixTheme.colors
	val current by rememberUpdatedState(timeline)
	// Whole seconds, so the texts are only set again when they change.
	val position by remember(controller) { derivedStateOf { (controller.seekTarget ?: current.position()) / 1_000 * 1_000 } }
	val duration by remember { derivedStateOf { current.duration()?.takeIf { it > 0 } } }
	val isLong = (duration ?: position) >= 3_600_000
	Row(
		Modifier.fillMaxWidth(),
		horizontalArrangement = Arrangement.spacedBy(20.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(formatTime(position), mono(400, 19), Modifier.width((if (isLong) 96 else 74).px), color = colors.ink(.75f))
		Scrubber(state, timeline, controller, duration, group, onExit)
		val total = duration
		if (total != null) {
			Text(
				"-" + formatTime(total / 1_000 * 1_000 - position),
				// The minus sign stays in front in every language.
				mono(400, 19).copy(textDirection = TextDirection.Ltr),
				Modifier.width((if (isLong) 108 else 96).px),
				color = colors.ink(.45f),
				align = if (LocalLayoutDirection.current == LayoutDirection.Rtl) TextAlign.Left else TextAlign.Right,
			)
		}
	}
}

@Composable
private fun RowScope.Scrubber(
	state: PlayerState,
	timeline: PlayerTimeline,
	controller: PlayerController,
	duration: Long?,
	group: FocusGroup?,
	onExit: (Move) -> Boolean,
) {
	val isFocused = group?.isFocused("thumb")?.value ?: false
	val isKnob = state.canSeek && duration != null
	Box(Modifier.weight(1f).height(8.px)) {
		Box(
			Modifier
				.fillMaxSize()
				.then(
					if (group != null && state.canSeek) Modifier.scrubberFocus(timeline, controller, duration, group, onExit) else Modifier,
				),
		) {
			Track(state.chapterMarks, timeline, controller, duration, isKnob, isFocused)
		}
		val target = controller.seekTarget
		if (target != null && duration != null) SeekPreview(target, target.toFloat() / duration, timeline.thumbnail)
	}
}

@Composable
private fun Modifier.scrubberFocus(
	timeline: PlayerTimeline,
	controller: PlayerController,
	duration: Long?,
	group: FocusGroup,
	onExit: (Move) -> Boolean,
): Modifier {
	val description = stringResource(R.string.crackflix_player_position)
	val positionOf = stringResource(R.string.crackflix_player_position_of)
	return this
		.focusGroup(group, FocusLayout.Column, onExit)
		.onKeyEvent { event -> event.isDown && controller.onSeekPress(event) }
		.focusItem(group, "thumb")
		.pressable(role = null, onPress = controller::togglePlayPause)
		.semantics {
			contentDescription = description
			val position = formatTime(timeline.position())
			stateDescription = if (duration != null) positionOf.format(position, formatTime(duration)) else position
			if (duration != null) {
				setProgress { target ->
					controller.seekBy((target * duration).toLong() - timeline.position())
					true
				}
			}
		}
}

@Composable
private fun Track(
	marks: List<Long>,
	timeline: PlayerTimeline,
	controller: PlayerController,
	duration: Long?,
	isKnob: Boolean,
	isFocused: Boolean,
) {
	val colors = CrackflixTheme.colors
	val accent = CrackflixTheme.appearance.accent
	val transition = rememberFocusTransition(isFocused)
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	Canvas(Modifier.fillMaxSize()) {
		fun fraction(millis: Long) = if (duration == null) 0f else (millis.toFloat() / duration).coerceIn(0f, 1f)
		// Time runs with the reading direction, so the whole track is mirrored.
		scale(if (isRtl) -1f else 1f, 1f) {
			val growth = transition.ringAlpha
			val bar = Size(size.width, size.height + 2.px.toPx() * growth)
			withTransform({ translate(top = (size.height - bar.height) / 2) }) {
				val corner = CornerRadius(bar.height / 2)
				val played = fraction(controller.seekTarget ?: timeline.position())
				drawRoundRect(colors.lift(.15f), size = bar, cornerRadius = corner)
				drawRoundRect(colors.lift(.22f), size = bar.copy(width = bar.width * fraction(timeline.buffered())), cornerRadius = corner)
				// The gradient spans the played part, not the whole bar.
				inset(0f, 0f, size.width * (1 - played), size.height - bar.height) { drawRoundRect(accent.progress, cornerRadius = corner) }
				marks.map(::fraction).forEach { mark -> if (mark > 0f && mark < 1f) drawMark(mark, bar.height, colors.ground(.7f)) }
			}
			if (isKnob) {
				val center = Offset(size.width * fraction(controller.seekTarget ?: timeline.position()), size.height / 2)
				drawCircle(accent.glow.copy(alpha = .55f), (16 + 3 * growth).px.toPx(), center)
				drawCircle(colors.solid, (11 + 2 * growth).px.toPx(), center)
			}
		}
	}
}

/** A cut in the bar where a chapter starts. */
private fun DrawScope.drawMark(fraction: Float, height: Float, color: Color) {
	val width = 2.px.toPx()
	drawRect(color, Offset(size.width * fraction - width / 2, 0f), Size(width, height))
}

/** The preview picture above the thumb, or the time when the video has no pictures. It stays within the bar at both ends. */
@Composable
private fun SeekPreview(position: Long, fraction: Float, thumbnail: ((Long) -> SeekThumbnail?)?) {
	Box(
		Modifier.layout { measurable, constraints ->
			val preview = measurable.measure(Constraints())
			val margin = PreviewMargin.px.roundToPx()
			val start = (constraints.maxWidth * fraction - preview.width / 2f).roundToInt()
				.coerceIn(-margin, constraints.maxWidth + margin - preview.width)
			layout(constraints.maxWidth, constraints.maxHeight) {
				preview.placeRelative(start, constraints.maxHeight - PreviewGap.px.roundToPx() - preview.height)
			}
		},
	) {
		if (thumbnail != null) PreviewFrame(thumbnail(position)) else PreviewTime(position)
	}
}

/** How far the preview may reach past the ends of the bar, over the times beside it. */
private const val PreviewMargin = 94

/** From the bottom of the bar to the bottom of the preview. */
private const val PreviewGap = 52

@Composable
private fun PreviewFrame(thumbnail: SeekThumbnail?) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(16.px)
	Box(
		Modifier
			.size(290.px, 164.px)
			.dropShadow(shape, cssShadow(y = 26, blur = 60, color = colors.shadow.copy(alpha = .5f)))
			.clip(shape)
			.background(colors.ground(.6f))
			.background(cssLinearGradient(155f, 0f to colors.ink(.2f), 1f to colors.ink(.06f)))
			.background(rememberStripes(11.px, alpha = .07f)),
	) {
		if (thumbnail != null) {
			// Shown whole: a wide film keeps its black bars instead of losing its sides.
			Canvas(Modifier.fillMaxSize().background(colors.player)) {
				val scale = minOf(size.width / thumbnail.size.width, size.height / thumbnail.size.height)
				val picture = IntSize((thumbnail.size.width * scale).roundToInt(), (thumbnail.size.height * scale).roundToInt())
				val start = IntOffset((size.width.roundToInt() - picture.width) / 2, (size.height.roundToInt() - picture.height) / 2)
				drawImage(thumbnail.sheet, thumbnail.offset, thumbnail.size, start, picture)
			}
		}
		Box(Modifier.fillMaxSize().border(1.px, colors.lift(.18f), shape))
	}
}

@Composable
private fun PreviewTime(position: Long) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(12.px)
	Text(
		formatTime(position),
		mono(500, 24),
		Modifier
			.background(colors.modal, shape)
			.border(1.px, colors.lift(.14f), shape)
			.padding(horizontal = 18.px, vertical = 13.px),
	)
}
