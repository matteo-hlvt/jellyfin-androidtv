package app.crackflix.tv.ui.detail

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.PivotScroller
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** An overview or biography with a limited number of lines. */
internal class ReadMore(
	val text: String?,
	val style: TextStyle,
	val width: Int,
	val maxLines: Int,
	/** Holds the text while it is cut off. It cannot take focus when all of it is visible. */
	val group: FocusGroup,
)

/** Works out whether [text] fits into [maxLines] lines of [width] design pixels, before it is laid out. */
@Composable
internal fun rememberReadMore(text: String?, style: TextStyle, width: Int, maxLines: Int): ReadMore {
	val lines = rememberLineCount(text, style, width)
	val group = rememberFocusGroup("overview", listOf("text".takeIf { lines > maxLines }), owner = null)
	return ReadMore(text, style, width, maxLines, group)
}

/** The number of lines [text] takes at a width of [width] design pixels. */
@Composable
internal fun rememberLineCount(text: String?, style: TextStyle, width: Int): Int {
	val measurer = rememberTextMeasurer(cacheSize = 1)
	val density = LocalDensity.current
	return remember(text, style, width, density) {
		if (text == null) return@remember 0
		measurer.measure(text, style, constraints = Constraints(maxWidth = with(density) { width.px.roundToPx() })).lineCount
	}
}

/** The text itself. When it is cut off it can be focused, and select opens all of it under [title]. */
@Composable
internal fun ReadMoreText(readMore: ReadMore, title: String, modifier: Modifier = Modifier, color: Color) {
	if (readMore.text == null) return
	val group = readMore.group
	Box(modifier.width(readMore.width.px)) {
		if (!group.canFocus) {
			Text(readMore.text, readMore.style, color = color, maxLines = readMore.maxLines)
			return@Box
		}
		val colors = CrackflixTheme.colors
		val focused by group.isFocused("text")
		val shape = RoundedCornerShape(12.px)
		var isOpen by rememberSaveable { mutableStateOf(false) }
		if (focused) {
			// The highlight reaches past the text, so the lines keep their place when it appears.
			Box(
				Modifier
					.matchParentSize()
					.outset(horizontal = 16, vertical = 5)
					.background(colors.lift(.08f), shape)
					.border(2.px, colors.ink(.55f), shape),
			)
		}
		Text(
			readMore.text,
			readMore.style,
			Modifier
				.focusGroup(group, FocusLayout.Column)
				.focusItem(group, "text")
				.pressable(label = stringResource(R.string.crackflix_detail_read_more)) { isOpen = true },
			color = if (focused) colors.ink(.92f) else color,
			maxLines = readMore.maxLines,
		)
		if (isOpen) ReadMoreDialog(title, readMore.text) { isOpen = false }
	}
}

/** A long text in full. Up and Down scroll it; select and BACK close it. */
@Composable
internal fun ReadMoreDialog(title: String, text: String, onDismiss: () -> Unit) {
	Dialog(title, onDismiss, width = 980, entry = "text") {
		Text(title, rubik(600, 30, 1.1, -.014), Modifier.padding(bottom = 20.px).semantics { heading() }, maxLines = 2)
		val group = rememberFocusGroup("text", listOf("text"))
		val state = rememberScrollState()
		val scroller = rememberPivotScroller(state)
		val density = LocalDensity.current
		Box(Modifier.fillMaxWidth()) {
			Text(
				text,
				rubik(400, 21, ReadMoreLine / 21f),
				Modifier
					.widthIn(max = 880.px)
					.heightIn(max = (ReadMoreLine * ReadMoreLines).px)
					.focusGroup(group, FocusLayout.Column) { move ->
						val lines = if (move == Move.Down) 4 else if (move == Move.Up) -4 else return@focusGroup false
						with(density) {
							val target = (state.value + (ReadMoreLine * lines).px.toPx()).coerceIn(0f, state.maxValue.toFloat())
							scroller.scrollTo(target, (ReadMoreLine * ReadMoreLines).px.toPx())
						}
						true
					}
					.focusItem(group, "text")
					.pressable(role = null, label = stringResource(R.string.crackflix_detail_close), onPress = onDismiss)
					.verticalScroll(state, enabled = false),
				color = CrackflixTheme.colors.ink(.82f),
				maxLines = Int.MAX_VALUE,
			)
			ScrollMark(state, Modifier.matchParentSize())
		}
	}
}

private const val ReadMoreLine = 34
private const val ReadMoreLines = 20

/** Shows how far a text has been scrolled, at its end edge. Draws nothing when all of it is visible. */
@Composable
private fun ScrollMark(state: ScrollState, modifier: Modifier) {
	val colors = CrackflixTheme.colors
	Box(
		modifier.drawBehind {
			if (state.maxValue == 0) return@drawBehind
			val bar = Size(4.px.toPx(), size.height * size.height / (size.height + state.maxValue))
			val radius = CornerRadius(bar.width / 2)
			val x = if (layoutDirection == LayoutDirection.Rtl) 0f else size.width - bar.width
			drawRoundRect(colors.lift(.08f), Offset(x, 0f), Size(bar.width, size.height), radius)
			drawRoundRect(colors.ink(.5f), Offset(x, (size.height - bar.height) * state.value / state.maxValue), bar, radius)
		},
	)
}

/** A scroller for a plain scrolling row or column. */
@Composable
internal fun rememberPivotScroller(state: ScrollState): PivotScroller {
	val scope = rememberCoroutineScope()
	val pace = LocalFocusHost.current.pace
	val instant = CrackflixTheme.appearance.reduceMotion
	return remember(state, scope, pace, instant) {
		PivotScroller(scope, state, pace, instant, offset = { state.value.toFloat() }, jump = { state.scrollTo(it.toInt()) })
	}
}

/** Lets a decoration reach past the bounds of its container without changing the layout. All values are design pixels. */
private fun Modifier.outset(horizontal: Int, vertical: Int): Modifier = layout { measurable, constraints ->
	val x = horizontal.px.roundToPx()
	val y = vertical.px.roundToPx()
	val placeable = measurable.measure(Constraints.fixed(constraints.maxWidth + 2 * x, constraints.maxHeight + 2 * y))
	layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(-x, -y) }
}
