package app.crackflix.tv.ui.icon

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.theme.BrandGradient
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.ProfileGradient
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.px

/** The crescent logo: a gradient disc partly covered by a second, dark disc. Decorative. */
@Composable
fun MoonLogo(size: Dp, modifier: Modifier = Modifier, notch: Color = CrackflixTheme.colors.railNotch) {
	// Proportions from the 48 px rail logo, whose notch is 42 px wide and sits 6 px above and 10 px outside it.
	Box(modifier.size(size), contentAlignment = AbsoluteAlignment.TopLeft) {
		Box(
			Modifier
				.size(size)
				.dropShadow(CircleShape, cssShadow(y = 8, blur = 24, color = CrackflixPalette.Cyan.copy(alpha = .35f)))
				.background(BrandGradient, CircleShape),
		)
		Box(
			Modifier
				// Absolute, because a logo is never mirrored.
				.absoluteOffset(x = size * (16f / 48f), y = size * (-6f / 48f))
				.size(size * (42f / 48f))
				.background(notch, CircleShape),
		)
	}
}

/** The CRACKFLIX wordmark. */
@Composable
fun Wordmark(height: Dp, modifier: Modifier = Modifier) {
	Image(
		painter = painterResource(R.drawable.crackflix_wordmark),
		contentDescription = "Crackflix",
		contentScale = ContentScale.FillHeight,
		modifier = modifier.height(height),
	)
}

private val TomatoLeaf by lazy(LazyThreadSafetyMode.NONE) {
	PathParser().parsePathString(
		"M3.6 8.4Q6.3 6 8.9 5.9 7.6 3.9 8.4 2.4 9.9 3.8 10.7 5.3 11 2.9 12 1.9 13 3.5 13.2 5.4 14.9 3.6 16.7 3.4 16 5.2 15.2 6.3 " +
			"17.6 6.8 18.9 8.1 16.4 9.6 13.6 9.9 12.8 11.4 11.6 11.9 10 10.6 7.8 10.2Z",
	).toPath()
}

/** The critics' score mark. Decorative, always followed by the percentage. */
@Composable
fun TomatoIcon(size: Dp, modifier: Modifier = Modifier) {
	Canvas(modifier.size(size).graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }) {
		val scale = this.size.minDimension / 24f
		withTransform({ scale(scale, scale, pivot = Offset.Zero) }) {
			drawCircle(CrackflixPalette.Rotten, radius = 7.5f, center = Offset(12.3f, 15.4f), style = Stroke(1.9f))
			// The leaf cuts a gap out of the fruit's outline before it is drawn on top.
			drawPath(TomatoLeaf, Color.Black, blendMode = BlendMode.Clear)
			drawPath(
				TomatoLeaf,
				Color.Black,
				style = Stroke(3.1f, cap = StrokeCap.Round, join = StrokeJoin.Round),
				blendMode = BlendMode.Clear,
			)
			drawPath(TomatoLeaf, CrackflixPalette.Fresh, style = Stroke(1.8f, cap = StrokeCap.Round, join = StrokeJoin.Round))
		}
	}
}

/** A round picture frame with the brand's blue fill, used for profile initials. */
@Composable
internal fun BrandDisc(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
	Box(modifier.clip(CircleShape), contentAlignment = Alignment.Center) {
		Box(Modifier.fillMaxSize().background(ProfileGradient))
		content()
	}
}
