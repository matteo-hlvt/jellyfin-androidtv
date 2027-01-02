package app.crackflix.tv.ui.image

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import app.crackflix.tv.ui.model.Art
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Side of the thumbnail colours are sampled from. */
private const val SampleSize = 16

/** Pixels duller or darker than this do not count as a colour. */
private const val MinimumSaturation = .22f
private const val MinimumValue = .18f

/**
 * The dominant colour of [art], or null while it is unknown or the picture is colourless. The last colour is kept until the next
 * one is ready, so moving between items never flashes back to the default.
 */
@Composable
fun rememberArtworkColor(art: Art?): Color? {
	val loader = LocalArtworkLoader.current ?: return null
	val context = LocalContext.current
	var color by remember { mutableStateOf<Color?>(null) }

	LaunchedEffect(loader, art?.url) {
		val url = art?.url ?: return@LaunchedEffect
		val request = ImageRequest.Builder(context).data(url).size(SampleSize).allowHardware(false).build()
		val result = loader.execute(request) as? SuccessResult ?: return@LaunchedEffect
		color = withContext(Dispatchers.Default) { dominantColor(result.image.toBitmap(SampleSize, SampleSize)) }
	}
	return color
}

/** Averages the vivid pixels, weighted by how colourful they are, and lifts the result so it reads as light. */
internal fun dominantColor(bitmap: Bitmap): Color? {
	val pixels = IntArray(bitmap.width * bitmap.height)
	bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
	val hsv = FloatArray(3)
	var red = 0f
	var green = 0f
	var blue = 0f
	var total = 0f
	for (pixel in pixels) {
		android.graphics.Color.colorToHSV(pixel, hsv)
		if (hsv[1] < MinimumSaturation || hsv[2] < MinimumValue) continue
		val weight = hsv[1] * hsv[2]
		red += android.graphics.Color.red(pixel) * weight
		green += android.graphics.Color.green(pixel) * weight
		blue += android.graphics.Color.blue(pixel) * weight
		total += weight
	}
	if (total < pixels.size * .02f) return null
	android.graphics.Color.RGBToHSV((red / total).toInt(), (green / total).toInt(), (blue / total).toInt(), hsv)
	hsv[1] = hsv[1].coerceIn(.35f, .75f)
	hsv[2] = hsv[2].coerceAtLeast(.85f)
	return Color(android.graphics.Color.HSVToColor(hsv))
}
