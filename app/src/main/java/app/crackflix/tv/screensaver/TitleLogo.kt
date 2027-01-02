package app.crackflix.tv.screensaver

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.dp

/** The logo of a movie or series. Many have empty space around them, so that only [visible] can touch the edge of the screen. */
data class TitleLogo(val bitmap: Bitmap, val visible: IntRect) {
	companion object {
		/** Looks at every pixel of [bitmap], so not on the main thread. */
		fun of(bitmap: Bitmap) = TitleLogo(bitmap, bitmap.visiblePart())
	}
}

/** Shows the visible part of [logo] at the size it has when the whole logo is at most 35 % of the screen wide and 75 dp high. */
@Composable
fun TitleLogoImage(logo: TitleLogo, contentDescription: String?) = BoxWithConstraints {
	val painter = remember(logo) { BitmapPainter(logo.bitmap.asImageBitmap(), logo.visible.topLeft, logo.visible.size) }
	with(LocalDensity.current) {
		val scale = minOf(1f, constraints.maxWidth * .35f / logo.bitmap.width, 75.dp.toPx() / logo.bitmap.height)
		Image(
			painter = painter,
			contentDescription = contentDescription,
			modifier = Modifier.size((logo.visible.width * scale).toDp(), (logo.visible.height * scale).toDp()),
		)
	}
}

private fun Bitmap.visiblePart(): IntRect {
	val everything = IntRect(0, 0, width, height)
	if (!hasAlpha()) return everything

	val row = IntArray(width)
	fun isVisible(pixel: Int) = pixel ushr 24 >= FaintestAlpha
	var (left, top, right, bottom) = listOf(width, height, 0, 0)
	for (y in 0 until height) {
		getPixels(row, 0, width, 0, y, width, 1)
		val first = row.indexOfFirst(::isVisible)
		if (first < 0) continue
		left = minOf(left, first)
		right = maxOf(right, row.indexOfLast(::isVisible) + 1)
		top = minOf(top, y)
		bottom = y + 1
	}
	return if (right > left) IntRect(left, top, right, bottom) else everything
}

/** Of 255. Soft shadows end long after they can be seen. */
private const val FaintestAlpha = 24
