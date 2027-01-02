package app.crackflix.tv.ui.image

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import coil3.ImageLoader
import coil3.compose.AsyncImage
import coil3.compose.AsyncImagePainter
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import coil3.request.crossfade
import kotlin.math.sqrt

/** The image loader the app shares with the rest of the client. Without one every picture shows its fallback. */
val LocalArtworkLoader = staticCompositionLocalOf<ImageLoader?> { null }

/** Artwork is always dark, in both themes, so text on it is always light. */
private val OnArtwork = Color(0xFFF4F6FB)

/** Lightness of the fallback tint's two ends. */
enum class ArtTint(internal val start: Float, internal val end: Float) {
	Row(.30f, .11f),
	Grid(.27f, .09f),
	Hero(.34f, .11f),
	Studio(.24f, .10f),
	Cast(.30f, .14f),
}

/** The two-tone fill behind artwork that has not loaded or does not exist. */
fun artworkTint(hue: Int, tint: ArtTint): Brush = cssLinearGradient(
	155f,
	0f to Color.hsl(hue.toFloat(), .44f, tint.start),
	1f to Color.hsl(hue.toFloat(), .60f, tint.end),
)

/** Diagonal hairlines that mark a surface as a placeholder. [period] is the distance between lines. */
@Composable
fun rememberStripes(period: Dp = 10.px, line: Dp = 2.px, alpha: Float = .05f): Brush {
	val density = LocalDensity.current
	return remember(density, period, line, alpha) {
		with(density) { StripeBrush(period.toPx(), line.toPx() / period.toPx(), Color.White.copy(alpha = alpha)) }
	}
}

private data class StripeBrush(val period: Float, val fraction: Float, val color: Color) : ShaderBrush() {
	override fun createShader(size: Size): Shader {
		val step = period / sqrt(2f)
		val clear = color.copy(alpha = 0f)
		return LinearGradientShader(
			from = Offset.Zero,
			to = Offset(step, step),
			colors = listOf(color, color, clear, clear),
			colorStops = listOf(0f, fraction, fraction, 1f),
			tileMode = TileMode.Repeated,
		)
	}
}

/**
 * Shows [art], cropped to fill. There is no shimmer and no crossfade: the tinted, striped fallback is replaced the moment the
 * picture is ready. If there is no picture at all, [title] is shown in its place.
 *
 * @param tag aspect label in the corner of the fallback, "2:3" or "16:9".
 */
@Composable
fun Artwork(
	art: Art?,
	modifier: Modifier = Modifier,
	tag: String? = null,
	title: String? = null,
	titleStyle: TextStyle = FallbackTitle,
	titleAlpha: Float = .84f,
	tint: ArtTint = ArtTint.Row,
	contentScale: ContentScale = ContentScale.Crop,
	alignment: Alignment = Alignment.Center,
) {
	val loader = LocalArtworkLoader.current
	val url = art?.url
	var state by remember(url, loader) { mutableStateOf(if (url == null || loader == null) PictureState.Missing else PictureState.Loading) }

	// Decorative: the card or page around it already carries the title.
	Box(modifier.clearAndSetSemantics {}) {
		if (state != PictureState.Shown) {
			val hue = art?.hue ?: 216
			Box(Modifier.fillMaxSize().background(remember(hue, tint) { artworkTint(hue, tint) }).background(rememberStripes()))
			if (tag != null) {
				Text(tag, CrackflixType.AspectTag, Modifier.padding(start = 11.px, top = 9.px), color = OnArtwork.copy(alpha = .42f))
			}
			if (title != null && state == PictureState.Missing) {
				Text(
					title,
					titleStyle,
					Modifier.align(Alignment.Center).padding(16.px),
					color = OnArtwork.copy(alpha = titleAlpha),
					maxLines = 4,
					align = TextAlign.Center,
				)
			}
		}
		if (url != null && loader != null && state != PictureState.Missing) {
			val context = LocalContext.current
			AsyncImage(
				model = remember(context, art) { art.toRequest(context) },
				contentDescription = null,
				imageLoader = loader,
				contentScale = contentScale,
				alignment = alignment,
				onState = { painter ->
					state = when (painter) {
						is AsyncImagePainter.State.Success -> PictureState.Shown
						is AsyncImagePainter.State.Error -> PictureState.Missing
						else -> state
					}
				},
				modifier = Modifier.fillMaxSize(),
			)
		}
	}
}

/**
 * Shows [art] uncropped on a transparent ground, such as a title logo. Renders [fallback] when there is no picture or it fails to
 * load, and nothing while it loads, so text never flashes before a logo.
 */
@Composable
fun LogoArtwork(
	art: Art?,
	modifier: Modifier = Modifier,
	alignment: Alignment = Alignment.CenterStart,
	contentDescription: String? = null,
	contentScale: ContentScale = ContentScale.Fit,
	fallback: @Composable () -> Unit,
) {
	val loader = LocalArtworkLoader.current
	val url = art?.url
	var failed by remember(url, loader) { mutableStateOf(false) }

	if (url == null || loader == null || failed) {
		fallback()
	} else {
		val context = LocalContext.current
		AsyncImage(
			model = remember(context, art) { art.toRequest(context) },
			contentDescription = contentDescription,
			imageLoader = loader,
			contentScale = contentScale,
			alignment = alignment,
			onError = { failed = true },
			modifier = modifier,
		)
	}
}

private val FallbackTitle = rubik(500, 16, 1.3)

private enum class PictureState { Loading, Shown, Missing }

private fun Art.toRequest(context: Context): ImageRequest = ImageRequest.Builder(context)
	.data(url)
	.crossfade(false)
	.apply {
		if (headers.isNotEmpty()) {
			httpHeaders(NetworkHeaders.Builder().apply { headers.forEach { (name, value) -> set(name, value) } }.build())
		}
	}
	.build()
