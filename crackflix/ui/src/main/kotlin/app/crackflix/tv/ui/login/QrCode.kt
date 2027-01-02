package app.crackflix.tv.ui.login

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import com.google.zxing.WriterException
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.google.zxing.qrcode.encoder.ByteMatrix
import com.google.zxing.qrcode.encoder.Encoder
import java.net.URI
import java.net.URISyntaxException

/** The modules of the QR code for [content], or null when it is missing or too long for one. */
@Composable
internal fun rememberQrModules(content: String?): ByteMatrix? = remember(content) {
	if (content.isNullOrEmpty()) return@remember null
	try {
		Encoder.encode(content, ErrorCorrectionLevel.M).matrix
	} catch (_: WriterException) {
		null
	}
}

/**
 * Draws a QR code in the look of the app: round dots, and rounded corner marks in the colours of the moon. Every module keeps its place
 * and nothing covers the code, so cameras still read it. The caller leaves [QuietZone] modules of space around it.
 */
@Composable
internal fun QrCode(modules: ByteMatrix, size: Dp, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val ink = colors.ink()
	val marks = remember(colors) {
		// The colours of the moon are too pale to scan on a light card.
		val stops = listOf(CrackflixPalette.Cyan, CrackflixPalette.Violet, CrackflixPalette.Pink)
			.map { if (colors.isLight) lerp(it, ink, .5f) else it }
		cssLinearGradient(135f, 0f to stops[0], .5f to stops[1], 1f to stops[2])
	}
	Box(
		modifier.size(size).drawWithCache {
			val module = this.size.minDimension / modules.width
			val found = marksOf(modules.width)
			val dots = Path()
			for (y in 0 until modules.height) {
				for (x in 0 until modules.width) {
					if (modules[x, y].toInt() != 1 || found.any { x in it.x until it.x + it.size && y in it.y until it.y + it.size }) continue
					dots.addOval(Rect(Offset((x + .5f) * module, (y + .5f) * module), DotSize / 2 * module))
				}
			}
			val shapes = Path()
			for (mark in found) {
				shapes.addSquare(mark, inset = 0f, radius = mark.size * .32f, module)
				shapes.addSquare(mark, inset = 1f, radius = mark.size * .32f - 1, module)
				shapes.addSquare(mark, inset = 2f, radius = if (mark.size == CornerSize) 1f else .25f, module)
			}
			// Each square cuts the one inside it out of itself, which leaves a ring around a dot.
			shapes.fillType = PathFillType.EvenOdd
			onDrawBehind {
				drawPath(dots, ink)
				drawPath(shapes, marks)
			}
		},
	)
}

/** One of the squares by which a camera finds the code, in modules. */
private class Mark(val x: Int, val y: Int, val size: Int)

/** The three large marks, and the small one that codes of 25 to 45 modules have. Larger codes have several, which stay dots. */
private fun marksOf(width: Int): List<Mark> = listOfNotNull(
	Mark(0, 0, CornerSize),
	Mark(width - CornerSize, 0, CornerSize),
	Mark(0, width - CornerSize, CornerSize),
	Mark(width - 9, width - 9, 5).takeIf { width in 25..45 },
)

private fun Path.addSquare(mark: Mark, inset: Float, radius: Float, module: Float) = addRoundRect(
	RoundRect(
		left = (mark.x + inset) * module,
		top = (mark.y + inset) * module,
		right = (mark.x + mark.size - inset) * module,
		bottom = (mark.y + mark.size - inset) * module,
		cornerRadius = CornerRadius(radius * module),
	),
)

/** The part of a web address people can remember and type: host and path. Null when [url] is not a web address. */
internal fun readableAddress(url: String): String? = try {
	val uri = URI(url)
	uri.host?.let { host -> host + (if (uri.port > 0) ":${uri.port}" else "") + uri.path.orEmpty().trimEnd('/') }
} catch (_: URISyntaxException) {
	null
}

/** Modules of empty space a camera needs around the code. */
internal const val QuietZone = 4
private const val CornerSize = 7

/** Diameter of a dot, in modules. */
private const val DotSize = .8f
