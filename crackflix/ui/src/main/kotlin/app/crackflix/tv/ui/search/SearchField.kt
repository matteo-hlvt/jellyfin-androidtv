package app.crackflix.tv.ui.search

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlinx.coroutines.delay

/**
 * Shows what has been typed. It is a display, not a control: the keyboard below edits it. Only [voice] at its end can take focus.
 */
@Composable
internal fun SearchField(
	editor: QueryEditor,
	hint: String,
	isSearching: Boolean,
	modifier: Modifier = Modifier,
	voice: @Composable () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(18.px)
	val description = if (editor.text.isEmpty()) {
		stringResource(R.string.crackflix_search_field_empty)
	} else {
		stringResource(R.string.crackflix_search_field_description, editor.text)
	}
	Row(
		modifier
			.height(94.px)
			.background(colors.lift(.07f), shape)
			.border(1.px, CrackflixPalette.Cyan.copy(alpha = .45f), shape)
			.padding(start = 25.px, end = 21.px),
		horizontalArrangement = Arrangement.spacedBy(16.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(CrackflixIcons.Search, 26.px, tint = CrackflixPalette.Cyan.copy(alpha = .9f))
		Query(
			editor,
			hint,
			Modifier.weight(1f).clearAndSetSemantics {
				contentDescription = description
				liveRegion = LiveRegionMode.Polite
			},
		)
		SearchingLabel(isSearching)
		voice()
	}
}

/** The text around the caret. Text that is longer than the field moves along so the caret stays in view. */
@Composable
private fun Query(editor: QueryEditor, hint: String, modifier: Modifier) {
	val style = rubik(400, 32, 1, -.01)
	Layout(
		content = {
			Text(editor.text.take(editor.caret), style, overflow = TextOverflow.Visible)
			key(editor.text, editor.caret) { Caret() }
			if (editor.text.isEmpty()) {
				Text(hint, rubik(400, 24), color = CrackflixTheme.colors.ink(.34f))
			} else {
				Text(editor.text.drop(editor.caret), style, overflow = TextOverflow.Visible)
			}
		},
		modifier = modifier.clipToBounds(),
	) { measurables, constraints ->
		val free = Constraints()
		val before = measurables[0].measure(free)
		val caret = measurables[1].measure(free)
		val after = measurables[2].measure(if (editor.text.isEmpty()) Constraints(maxWidth = constraints.maxWidth - caret.width) else free)
		val height = maxOf(before.height, caret.height, after.height)
		val total = before.width + caret.width + after.width
		// Typed text keeps its own direction. Only the side it starts from follows the layout.
		val start = if (layoutDirection == LayoutDirection.Rtl) constraints.maxWidth - total else 0
		layout(constraints.maxWidth, height) {
			val x = start.coerceIn(-before.width, constraints.maxWidth - before.width - caret.width)
			before.place(x, (height - before.height) / 2)
			caret.place(x + before.width, (height - caret.height) / 2)
			after.place(x + before.width + caret.width, (height - after.height) / 2)
		}
	}
}

/** The caret. It stays solid for a moment after every change, so it never disappears while typing. */
@Composable
private fun Caret() {
	val alpha = if (CrackflixTheme.appearance.reduceMotion) {
		null
	} else {
		rememberInfiniteTransition(label = "caret").animateFloat(
			initialValue = 1f,
			targetValue = 0f,
			animationSpec = infiniteRepeatable(
				keyframes {
					durationMillis = CaretPeriod
					1f at 0 using LinearEasing
					1f at CaretPeriod * 5 / 10
					0f at CaretPeriod * 6 / 10
					0f at CaretPeriod * 9 / 10
					1f at CaretPeriod
				},
				RepeatMode.Restart,
			),
			label = "caret",
		)
	}
	Box(
		Modifier
			.padding(horizontal = 4.px)
			.size(2.px, 36.px)
			.graphicsLayer { this.alpha = alpha?.value ?: 1f }
			.background(CrackflixPalette.Cyan),
	)
}

private const val CaretPeriod = 1_100

/** Appears only when an answer takes a while, so quick ones do not make it flicker. */
@Composable
private fun SearchingLabel(isSearching: Boolean) {
	var isSlow by remember { mutableStateOf(false) }
	LaunchedEffect(isSearching) {
		if (isSearching) delay(SlowAnswer)
		isSlow = isSearching
	}
	if (isSlow) {
		Text(stringResource(R.string.crackflix_search_searching).uppercase(), mono(400, 11, 1, .12), color = CrackflixTheme.colors.ink(.44f))
	}
}

private const val SlowAnswer = 500L

/** Starts and stops voice search. */
@Composable
internal fun VoicePill(isListening: Boolean, onPress: () -> Unit, modifier: Modifier = Modifier, onExit: (Move) -> Boolean) {
	val colors = CrackflixTheme.colors
	val group = rememberFocusGroup(VoiceRegion, listOf("pill"))
	val focused by group.isFocused("pill")
	val shape = RoundedCornerShape(12.px)
	val tint = if (isListening) colors.chipCyan.text else colors.ink(if (focused) 1f else .62f)
	val label = stringResource(if (isListening) R.string.crackflix_search_voice_listening else R.string.crackflix_search_voice)
	val description = stringResource(
		if (isListening) R.string.crackflix_search_voice_stop_description else R.string.crackflix_search_voice_description,
	)
	Box(modifier.focusGroup(group, FocusLayout.Row, onExit)) {
		Row(
			Modifier
				.height(46.px)
				.focusItem(group, "pill")
				.pressable(onPress = onPress)
				.focusRing(rememberFocusTransition(focused), shape, 12.px)
				.background(if (isListening) colors.chipCyan.fill else colors.lift(if (focused) .16f else .08f), shape)
				.padding(horizontal = 15.px),
			horizontalArrangement = Arrangement.spacedBy(9.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(CrackflixIcons.Mic, 19.px, tint = tint)
			Text(
				label.uppercase(),
				mono(400, 11, 1, .12),
				Modifier.clearAndSetSemantics {
					contentDescription = description
					liveRegion = LiveRegionMode.Polite
				},
				color = tint,
			)
		}
	}
}
