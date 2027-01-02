package app.crackflix.tv.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Brand hues that keep their value in both themes. */
object CrackflixPalette {
	val Cyan = Color(0xFF5CC8F2)
	val Violet = Color(0xFF8E7BF0)
	val Pink = Color(0xFFE86BC8)
	val Green = Color(0xFF4ADE9B)
	val Amber = Color(0xFFF0CE5A)
	val Star = Color(0xFFF0C05A)
	val Fresh = Color(0xFF3FCB6E)
	val Rotten = Color(0xFFF0574F)
	val Red = Color(0xFFF07A74)

	/** Text on a solid cyan, green or violet fill. */
	val OnCyan = Color(0xFF06121A)
	val OnGreen = Color(0xFF06231A)
	val OnViolet = Color(0xFF0B0820)
	val OnPink = Color(0xFF2A0A22)
}

/** The accent a profile picked in Settings. It tints the focus glow, progress and the active navigation tick only. */
enum class CrackflixAccent(val glow: Color, private val stops: List<Color>) {
	Aurora(CrackflixPalette.Cyan, listOf(CrackflixPalette.Cyan, CrackflixPalette.Pink)),
	Cyan(CrackflixPalette.Cyan, listOf(CrackflixPalette.Cyan, CrackflixPalette.Cyan)),
	Green(CrackflixPalette.Green, listOf(CrackflixPalette.Green, CrackflixPalette.Green)),
	Amber(CrackflixPalette.Star, listOf(CrackflixPalette.Star, CrackflixPalette.Star)),
	Pink(CrackflixPalette.Pink, listOf(CrackflixPalette.Pink, CrackflixPalette.Pink)),
	White(Color(0xFFF4F6FB), listOf(Color(0xFFF4F6FB), Color(0xFFF4F6FB))),
	;

	/** Fill of progress bars, sliders and the scrubber. */
	val progress: Brush = Brush.horizontalGradient(stops)

	/** Fill of the marker beside the selected rail item or settings section. */
	val tick: Brush = Brush.verticalGradient(stops)

	/** Fill of the swatch in Settings. */
	val swatch: Brush = cssLinearGradient(135f, *stops.mapIndexed { index, color -> index / (stops.size - 1f) to color }.toTypedArray())
}

/** Fill, hairline and text of a tinted chip. */
@Immutable
data class ChipColors(val fill: Color, val border: Color, val text: Color)

/** Colour roles for the whole app. Alpha steps are applied through [ink] and [lift] so both themes share one scale. */
@Immutable
class CrackflixColors internal constructor(
	val isLight: Boolean,
	/** Page background. */
	val ground: Color,
	/** Background behind video. */
	val player: Color,
	/** Rail glass. */
	val rail: Color,
	/** Fill of the disc that cuts the crescent out of the logo. */
	val railNotch: Color,
	/** Glass of modals and player panels. */
	val modal: Color,
	/** Dim layer between a modal and the page. */
	val scrim: Color,
	private val inkBase: Color,
	private val liftBase: Color,
	/** Fill of primary buttons, the focused keyboard key and play/pause. */
	val solid: Color,
	/** Text on [solid]. */
	val onSolid: Color,
	/** The focus ring on artwork and dark controls (ring A). */
	val ring: Color,
	val chipCyan: ChipColors,
	val chipViolet: ChipColors,
	val chipGreen: ChipColors,
	val chipAmber: ChipColors,
	val chipPink: ChipColors,
	val chipRed: ChipColors,
	val chipNeutral: ChipColors,
	/** Card and panel shadow. */
	val shadow: Color,
) {
	/** Text and icon colour at one of the design's opacity steps. */
	fun ink(alpha: Float = 1f): Color = inkBase.copy(alpha = alpha)

	/** Translucent fill or hairline over the ground: white on the dark theme, near-black on the light theme. */
	fun lift(alpha: Float): Color = liftBase.copy(alpha = alpha)

	/** The ground at reduced opacity, for fades over artwork. */
	fun ground(alpha: Float): Color = ground.copy(alpha = alpha)

	fun chip(tone: ChipTone): ChipColors = when (tone) {
		ChipTone.Cyan -> chipCyan
		ChipTone.Violet -> chipViolet
		ChipTone.Green -> chipGreen
		ChipTone.Amber -> chipAmber
		ChipTone.Pink -> chipPink
		ChipTone.Red -> chipRed
		ChipTone.Neutral -> chipNeutral
	}

	companion object {
		private val Ink = Color(0xFFF4F6FB)
		private val Ground = Color(0xFF0A0E18)

		val Dark = CrackflixColors(
			isLight = false,
			ground = Ground,
			player = Color(0xFF05070C),
			rail = Color(0xFF080B13).copy(alpha = .55f),
			railNotch = Color(0xFF0B0F19),
			modal = Color(0xFF0C101A).copy(alpha = .92f),
			scrim = Color(0xFF06090F).copy(alpha = .72f),
			inkBase = Ink,
			liftBase = Color.White,
			solid = Ink,
			onSolid = Ground,
			ring = Ink,
			chipCyan = ChipColors(CrackflixPalette.Cyan.copy(alpha = .14f), CrackflixPalette.Cyan.copy(alpha = .3f), Color(0xFF9BDDF7)),
			chipViolet = ChipColors(CrackflixPalette.Violet.copy(alpha = .16f), CrackflixPalette.Violet.copy(alpha = .32f), Color(0xFFBDB2F7)),
			chipGreen = ChipColors(CrackflixPalette.Green.copy(alpha = .14f), CrackflixPalette.Green.copy(alpha = .28f), Color(0xFF8FEEC0)),
			chipAmber = ChipColors(CrackflixPalette.Amber.copy(alpha = .14f), CrackflixPalette.Amber.copy(alpha = .34f), Color(0xFFF2CE7C)),
			chipPink = ChipColors(CrackflixPalette.Pink.copy(alpha = .16f), CrackflixPalette.Pink.copy(alpha = .32f), Color(0xFFF0A0DA)),
			chipRed = ChipColors(CrackflixPalette.Rotten.copy(alpha = .14f), CrackflixPalette.Rotten.copy(alpha = .32f), Color(0xFFF5A39E)),
			chipNeutral = ChipColors(Color.White.copy(alpha = .06f), Color.White.copy(alpha = .12f), Ink.copy(alpha = .58f)),
			shadow = Color.Black,
		)

		val Light = CrackflixColors(
			isLight = true,
			ground = Color(0xFFF4F5F0),
			player = Color(0xFF05070C),
			rail = Color(0xFFE9EAE4).copy(alpha = .82f),
			railNotch = Color(0xFFE9EAE4),
			modal = Color(0xFFFBFBF8).copy(alpha = .97f),
			scrim = Color(0xFF20242E).copy(alpha = .46f),
			inkBase = Color(0xFF10141F),
			liftBase = Color(0xFF10141F),
			solid = Color(0xFF10141F),
			onSolid = Color(0xFFF8F9F5),
			ring = Color(0xFF10141F),
			chipCyan = ChipColors(Color(0xFF0B7FB0).copy(alpha = .1f), Color(0xFF0B7FB0).copy(alpha = .3f), Color(0xFF07648C)),
			chipViolet = ChipColors(Color(0xFF5B45CF).copy(alpha = .1f), Color(0xFF5B45CF).copy(alpha = .28f), Color(0xFF4A37B0)),
			chipGreen = ChipColors(Color(0xFF0F8A56).copy(alpha = .11f), Color(0xFF0F8A56).copy(alpha = .3f), Color(0xFF0B6A42)),
			chipAmber = ChipColors(Color(0xFFA87408).copy(alpha = .12f), Color(0xFFA87408).copy(alpha = .34f), Color(0xFF7C5504)),
			chipPink = ChipColors(Color(0xFFB4318F).copy(alpha = .1f), Color(0xFFB4318F).copy(alpha = .3f), Color(0xFF93246F)),
			chipRed = ChipColors(Color(0xFFC4322A).copy(alpha = .1f), Color(0xFFC4322A).copy(alpha = .3f), Color(0xFF9E241D)),
			chipNeutral = Color(0xFF10141F).run { ChipColors(copy(alpha = .06f), copy(alpha = .14f), copy(alpha = .66f)) },
			shadow = Color(0xFF20242E),
		)
	}
}

/** Tone of a chip or status label. */
enum class ChipTone { Cyan, Violet, Green, Amber, Pink, Red, Neutral }

/** The three-stop brand gradient of the logo and avatars. */
val BrandGradient: Brush = cssLinearGradient(
	135f,
	0f to CrackflixPalette.Cyan,
	.52f to CrackflixPalette.Violet,
	1f to CrackflixPalette.Pink,
)

/** Fill behind a profile's initial. */
val ProfileGradient: Brush = cssLinearGradient(140f, 0f to Color(0xFF33507A), 1f to Color(0xFF1C2A44))

/** The clock's divider. */
val ClockRuleGradient: Brush = Brush.verticalGradient(
	0f to CrackflixPalette.Cyan,
	.54f to CrackflixPalette.Violet,
	1f to CrackflixPalette.Pink,
)

/** A linear gradient with CSS semantics: [degrees] clockwise from "to top", stops on the corner-to-corner gradient line. */
fun cssLinearGradient(degrees: Float, vararg stops: Pair<Float, Color>): ShaderBrush = CssLinearGradient(degrees, stops.toList())

@Immutable
private data class CssLinearGradient(val degrees: Float, val stops: List<Pair<Float, Color>>) : ShaderBrush() {
	override fun createShader(size: Size): Shader {
		val radians = Math.toRadians(degrees.toDouble())
		val directionX = sin(radians).toFloat()
		val directionY = -cos(radians).toFloat()
		val halfLength = (abs(size.width * directionX) + abs(size.height * directionY)) / 2f
		val centre = Offset(size.width / 2f, size.height / 2f)
		val reach = Offset(directionX * halfLength, directionY * halfLength)
		return LinearGradientShader(
			from = centre - reach,
			to = centre + reach,
			colors = stops.map { it.second },
			colorStops = stops.map { it.first },
		)
	}
}
