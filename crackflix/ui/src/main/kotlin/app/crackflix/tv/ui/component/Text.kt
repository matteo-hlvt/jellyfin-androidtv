package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import kotlin.math.roundToInt

/** Text in one of the design's styles. Single-line by default; long text ends in an ellipsis. */
@Composable
fun Text(
	text: String,
	style: TextStyle,
	modifier: Modifier = Modifier,
	color: Color = CrackflixTheme.colors.ink(),
	maxLines: Int = 1,
	align: TextAlign = TextAlign.Unspecified,
	overflow: TextOverflow = TextOverflow.Ellipsis,
) {
	val lineBox = remember { LineBox() }
	BasicText(
		text = text,
		style = style.copy(color = color, textAlign = align),
		maxLines = maxLines,
		softWrap = maxLines > 1,
		overflow = overflow,
		onTextLayout = lineBox,
		modifier = modifier.cssLineBox(lineBox, style),
	)
}

@Composable
fun Text(
	text: AnnotatedString,
	style: TextStyle,
	modifier: Modifier = Modifier,
	color: Color = CrackflixTheme.colors.ink(),
	maxLines: Int = 1,
	align: TextAlign = TextAlign.Unspecified,
	overflow: TextOverflow = TextOverflow.Ellipsis,
) {
	val lineBox = remember { LineBox() }
	BasicText(
		text = text,
		style = style.copy(color = color, textAlign = align),
		maxLines = maxLines,
		softWrap = maxLines > 1,
		overflow = overflow,
		onTextLayout = lineBox,
		modifier = modifier.cssLineBox(lineBox, style),
	)
}

/** Remembers how many lines a text took during measurement. */
private class LineBox : (TextLayoutResult) -> Unit {
	var lines = 1

	override fun invoke(result: TextLayoutResult) {
		lines = result.lineCount
	}
}

/**
 * Gives text the height it has in CSS: lines × line height, with the glyphs centred in it. Compose always reserves the full
 * height of the font, which would push everything below a tightly set line down.
 */
private fun Modifier.cssLineBox(lineBox: LineBox, style: TextStyle): Modifier = layout { measurable, constraints ->
	val placeable = measurable.measure(constraints.copy(minHeight = 0, maxHeight = Constraints.Infinity))
	val height = constraints.constrainHeight((style.lineHeight.toPx() * lineBox.lines).roundToInt())
	layout(placeable.width, height) { placeable.place(0, (height - placeable.height) / 2) }
}

/** Short facts on one line, separated by dots. */
@Composable
fun Facts(
	facts: List<String>,
	style: TextStyle,
	modifier: Modifier = Modifier,
	color: Color = CrackflixTheme.colors.ink(.66f),
	gap: Dp = 14.px,
	dot: Dp = 4.px,
) {
	Row(modifier, horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) {
		facts.forEachIndexed { index, fact ->
			if (index > 0) Box(Modifier.size(dot).background(CrackflixTheme.colors.ink(.34f), CircleShape))
			Text(fact, style, color = color)
		}
	}
}
