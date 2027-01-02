package app.crackflix.tv.ui.theme

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import app.crackflix.tv.ui.R

/** Language: titles, labels, body. */
val Rubik = FontFamily(
	Font(R.font.rubik_light, FontWeight.Light),
	Font(R.font.rubik_regular, FontWeight.Normal),
	Font(R.font.rubik_medium, FontWeight.Medium),
	Font(R.font.rubik_semibold, FontWeight.SemiBold),
	Font(R.font.rubik_bold, FontWeight.Bold),
)

/** Data: counts, years, durations, kickers and keycaps. */
val JetBrainsMono = FontFamily(
	Font(R.font.jetbrains_mono_regular, FontWeight.Normal),
	Font(R.font.jetbrains_mono_medium, FontWeight.Medium),
	Font(R.font.jetbrains_mono_semibold, FontWeight.SemiBold),
	Font(R.font.jetbrains_mono_bold, FontWeight.Bold),
)

private val CssLineHeight = LineHeightStyle(
	alignment = LineHeightStyle.Alignment.Center,
	trim = LineHeightStyle.Trim.None,
)

/**
 * A Rubik style written like the design's CSS shorthand. [size] and the line box are design pixels, [tracking] is in em.
 */
fun rubik(weight: Int, size: Number, lineHeight: Number = 1, tracking: Number = 0, italic: Boolean = false): TextStyle =
	cssText(Rubik, weight, size, lineHeight, tracking, italic)

/** A JetBrains Mono style written like the design's CSS shorthand. */
fun mono(weight: Int, size: Number, lineHeight: Number = 1, tracking: Number = 0): TextStyle =
	cssText(JetBrainsMono, weight, size, lineHeight, tracking, italic = false)

private fun cssText(family: FontFamily, weight: Int, size: Number, lineHeight: Number, tracking: Number, italic: Boolean) = TextStyle(
	fontFamily = family,
	fontWeight = FontWeight(weight),
	fontStyle = if (italic) FontStyle.Italic else FontStyle.Normal,
	fontSize = size.toFloat().textPx,
	lineHeight = (size.toFloat() * lineHeight.toFloat()).textPx,
	lineHeightStyle = CssLineHeight,
	letterSpacing = tracking.toFloat().em,
)

/** The design's named type steps. Use [rubik] and [mono] directly for one-off sizes. */
object CrackflixType {
	val Display = rubik(700, 56, 1.02, -.024)
	val PageTitle = rubik(600, 44, 1, -.018)
	val RowTitle = rubik(600, 28, 1, -.01)
	val PillTitle = rubik(600, 21)
	val CardTitle = rubik(500, 19, 1.25)
	val PosterTitle = rubik(500, 16, 1.25)
	val Button = rubik(600, 19)
	val SecondaryButton = rubik(500, 18)
	val Tab = rubik(500, 17)
	val Chip = rubik(500, 16)
	val Body = rubik(400, 19, 1.62)
	val Supporting = rubik(400, 15, 1.5)
	val Facts = rubik(400, 18)
	val PageCount = mono(400, 16, 1, .1)
	val RowCount = mono(400, 15, 1, .1)
	val CardMeta = mono(400, 14, 1, .06)
	val PosterMeta = mono(400, 13)
	val Legend = mono(400, 14, 1, .06)
	val Kicker = mono(400, 11, 1, .16)
	val AspectTag = mono(400, 9, 1, .12)
	val Clock = rubik(300, 56, .8, -.03)
}
