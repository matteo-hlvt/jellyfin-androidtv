package app.crackflix.tv.ui.component

import android.graphics.Matrix
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.image.LocalArtworkLoader
import app.crackflix.tv.ui.image.rememberArtworkColor
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.px

/** A soft pool of light behind the top of a page. Centre and radius are design pixels. */
@Immutable
data class Ambient(val color: Color, val alpha: Float = .12f, val x: Int = 880, val y: Int = 30, val radius: Int = 532) {
	companion object {
		val Movies = Ambient(CrackflixPalette.Cyan)
		val Series = Ambient(CrackflixPalette.Violet)
		val Genres = Ambient(CrackflixPalette.Pink, .1f, x = 1480, y = 110, radius = 480)
		val Favorites = Ambient(CrackflixPalette.Pink, .1f, x = 850, y = 10, radius = 506)
		val Seerr = Ambient(CrackflixPalette.Violet, .12f, x = 850, y = 0, radius = 506)
		val Search = Ambient(CrackflixPalette.Cyan, .13f, x = 350, y = 150, radius = 455)
		val Calendar = Ambient(CrackflixPalette.Cyan, .1f, x = 720, y = -10, radius = 480)
		val CalendarMonth = Ambient(CrackflixPalette.Violet, .1f, x = 1050, y = -30, radius = 513)
		val Rail = Ambient(CrackflixPalette.Cyan, .13f, x = 220, y = 500, radius = 365)
	}
}

/**
 * Draws [ambient] across the whole page. With the setting on, the light takes the colour of [art], the artwork in focus.
 */
@Composable
fun AmbientLight(ambient: Ambient, modifier: Modifier = Modifier, art: Art? = null) {
	val sampled = if (CrackflixTheme.appearance.ambientLight) rememberArtworkColor(art) else null
	val color by animateColorAsState(sampled ?: ambient.color, tween(400), label = "ambient")
	Box(
		modifier.fillMaxSize().drawBehind {
			val radius = ambient.radius.px.toPx()
			val centre = Offset(ambient.x.px.toPx(), ambient.y.px.toPx())
			drawCircle(
				Brush.radialGradient(listOf(color.copy(alpha = ambient.alpha), color.copy(alpha = 0f)), centre, radius),
				radius,
				centre,
			)
		},
	)
}

/** Which page a [Backdrop] sits behind. The two differ in height and in how strongly they fade. */
enum class BackdropStyle(internal val height: Int) { Home(790), Detail(700) }

/**
 * Full-width artwork behind the top of Home and the detail pages, faded into the ground so text on it stays readable. Without a
 * picture it shows a glow in the hue of [art].
 */
@Composable
fun Backdrop(art: Art?, style: BackdropStyle, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val hue = (art?.hue ?: 208).toFloat()
	val hasPicture = art?.url != null && LocalArtworkLoader.current != null
	Box(modifier.fillMaxWidth().height(style.height.px)) {
		Box(
			Modifier
				.fillMaxSize()
				.background(
					remember(hue, colors) {
						EllipseGradient(
							centre = if (style == BackdropStyle.Home) Offset(.74f, .14f) else Offset(.66f, .08f),
							reach = if (style == BackdropStyle.Home) Size(1.3f, 1f) else Size(1.15f, 1.05f),
							stops = listOf(
								0f to Color.hsl(hue, .46f, if (colors.isLight) .78f else .34f),
								.42f to Color.hsl(hue, .42f, if (colors.isLight) .86f else .19f),
								.78f to Color.hsl(hue, .40f, if (colors.isLight) .92f else .085f),
								1f to colors.ground,
							),
						)
					},
				)
				.background(rememberStripes(period = 13.px, alpha = .033f)),
		)
		if (hasPicture) Artwork(art, Modifier.fillMaxSize(), alignment = Alignment.TopCenter)
		Box(
			Modifier.fillMaxSize().background(
				if (style == BackdropStyle.Home) {
					Brush.verticalGradient(
						0f to colors.ground(.25f),
						.26f to colors.ground(0f),
						.58f to colors.ground(.55f),
						.82f to colors.ground(.93f),
						1f to colors.ground,
					)
				} else {
					Brush.verticalGradient(
						0f to colors.ground(.42f),
						.24f to colors.ground(.1f),
						.62f to colors.ground(.72f),
						1f to colors.ground,
					)
				},
			),
		)
		Box(
			Modifier.fillMaxSize().textScrim(
				width = if (style == BackdropStyle.Home) 1080.px else 1100.px,
				gradient = if (style == BackdropStyle.Home) {
					cssLinearGradient(96f, 0f to colors.ground(.94f), .4f to colors.ground(.72f), 1f to colors.ground(0f))
				} else {
					cssLinearGradient(96f, 0f to colors.ground(.9f), 1f to colors.ground(0f))
				},
			),
		)
	}
}

/**
 * Darkens the side with the text. The gradient belongs to an area of [width], but its end is slanted, so it is drawn to where it
 * has faded completely: cut off at [width] it would leave an edge in the picture.
 */
private fun Modifier.textScrim(width: Dp, gradient: ShaderBrush) = drawWithCache {
	val brush = ShaderBrush(gradient.createShader(Size(width.toPx(), size.height)))
	val direction = if (layoutDirection == LayoutDirection.Rtl) -1f else 1f
	onDrawBehind {
		scale(scaleX = direction, scaleY = 1f) { drawRect(brush) }
	}
}

/** Fades content into the ground along the bottom edge of the page. It ends where the letters of the quick jump index begin. */
@Composable
fun BoxScope.BottomFade(modifier: Modifier = Modifier, height: Int = 56, start: Int = RailWidth, end: Int = 0) {
	val colors = CrackflixTheme.colors
	Box(
		modifier
			.align(Alignment.BottomStart)
			.padding(start = start.px, end = end.px)
			.fillMaxWidth()
			.height(height.px)
			.background(Brush.verticalGradient(listOf(colors.ground(0f), colors.ground(.9f)))),
	)
}

/** CSS `radial-gradient(<reach> at <centre>)`. All values are fractions of the box. */
@Immutable
internal data class EllipseGradient(val centre: Offset, val reach: Size, val stops: List<Pair<Float, Color>>) : ShaderBrush() {
	override fun createShader(size: Size): Shader {
		val radiusX = size.width * reach.width
		val radiusY = size.height * reach.height
		val shader = RadialGradientShader(
			center = Offset.Zero,
			radius = 1f,
			colors = stops.map { it.second },
			colorStops = stops.map { it.first },
		)
		val matrix = Matrix().apply {
			setScale(radiusX, radiusY)
			postTranslate(size.width * centre.x, size.height * centre.y)
		}
		shader.setLocalMatrix(matrix)
		return shader
	}
}
