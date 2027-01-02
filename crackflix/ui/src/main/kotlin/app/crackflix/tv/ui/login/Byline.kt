package app.crackflix.tv.ui.login

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.layout.absolutePadding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.MotionDurationScale
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.withStyle
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.textPx
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The line below the logo, such as who runs the server. It is complete, unless it comes from [rememberTypedByline]. */
@Stable
class Byline internal constructor(val text: String, letters: Int) {
	constructor(text: String) : this(text, text.length)

	/** How many letters have been typed. */
	internal var letters by mutableIntStateOf(letters)
		private set

	internal val isTyped get() = letters == text.length

	internal var hasCursor by mutableStateOf(true)
		private set

	/** Types what is missing. After that the cursor blinks, for as long as this runs. */
	internal suspend fun type(isStill: Boolean) {
		if (isStill || currentCoroutineContext()[MotionDurationScale]?.scaleFactor == 0f) {
			letters = text.length
			return
		}
		delay(TypingDelay)
		while (!isTyped) {
			delay(LetterTime)
			letters++
		}
		delay(TypedTime)
		while (true) {
			delay(BlinkTime)
			// Only while the page is on the screen.
			withInfiniteAnimationFrameNanos { hasCursor = !hasCursor }
		}
	}
}

/**
 * A line that types itself. All pages of the sign-in share it, so that happens only once.
 *
 * @param awaitPage returns when the page can be seen.
 */
@Composable
fun rememberTypedByline(text: String?, awaitPage: suspend () -> Unit): Byline? {
	val byline = remember(text) { text?.let { Byline(it, letters = 0) } }
	val isStill = CrackflixTheme.appearance.reduceMotion
	LaunchedEffect(byline, isStill) {
		awaitPage()
		byline?.type(isStill)
	}
	return byline
}

/** Written like in a terminal: the last word is a name, whose ending has the colour of the cursor behind it. */
@Composable
internal fun BylineText(byline: Byline, modifier: Modifier = Modifier) {
	val ink = if (CrackflixTheme.colors.isLight) InkOnLight else Ink
	var line by remember { mutableStateOf<TextLayoutResult?>(null) }
	BasicText(
		text = remember(byline, ink) { inked(byline.text, ink) },
		// A name is not mirrored, and neither is the side its cursor is on.
		style = mono(400, TextSize, 1, Tracking).copy(textDirection = TextDirection.Ltr),
		maxLines = 1,
		softWrap = false,
		onTextLayout = { line = it },
		modifier = modifier
			.absolutePadding(right = ((CursorGap + CursorWidth) * TextSize).px)
			.drawWithContent {
				val end = line?.getHorizontalPosition(byline.letters, usePrimaryDirection = true) ?: return@drawWithContent
				// The whole line is there from the start, so nothing moves while it is typed.
				clipRect(right = if (byline.isTyped) size.width else end) { this@drawWithContent.drawContent() }
				if (byline.hasCursor) drawCursor(end, line!!.firstBaseline)
			},
	)
}

/** Stands on the line behind the letter that ends at [end]. */
private fun DrawScope.drawCursor(end: Float, baseline: Float) {
	fun pixels(part: Float) = (part * TextSize).textPx.toPx().roundToInt().toFloat()
	val block = Size(pixels(CursorWidth), pixels(CursorHeight))
	drawRect(Accent, Offset((end + pixels(CursorGap)).roundToInt().toFloat(), baseline.roundToInt() - block.height), block)
}

private fun inked(text: String, ink: Color): AnnotatedString = buildAnnotatedString {
	val name = text.lastIndexOf(' ') + 1
	val ending = text.lastIndexOf('.').takeIf { it > name } ?: text.length
	withStyle(SpanStyle(ink.copy(alpha = .62f))) { append(text.substring(0, name)) }
	withStyle(SpanStyle(ink, fontWeight = FontWeight.Bold)) { append(text.substring(name, ending)) }
	withStyle(SpanStyle(Accent, fontWeight = FontWeight.Bold)) { append(text.substring(ending)) }
}

private const val TextSize = 20
private const val Tracking = -.035f

// The cursor, as parts of the size.
private const val CursorGap = .2f
private const val CursorWidth = .24f
private const val CursorHeight = .72f

private val Ink = Color(0xFFF4F2ED)
private val InkOnLight = Color(0xFF0A0C10)
private val Accent = Color(0xFF6E56F8)

private const val TypingDelay = 500L
private const val LetterTime = 70L

/** How long the cursor rests after the last letter before it starts to blink. */
private const val TypedTime = 350L
private const val BlinkTime = 500L
