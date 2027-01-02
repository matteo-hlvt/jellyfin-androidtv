package app.crackflix.tv.screensaver

import android.graphics.Bitmap
import android.graphics.Color
import androidx.compose.ui.unit.IntRect
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TitleLogoTest {
	private val picture = Bitmap.createBitmap(80, 31, Bitmap.Config.ARGB_8888)

	@Test
	fun emptySpaceAroundALogoIsLeftOut() {
		picture.setPixel(10, 20, Color.WHITE)
		picture.setPixel(60, 8, Color.BLACK)
		picture.setPixel(75, 30, Color.argb(3, 0, 0, 0))
		assertEquals(IntRect(10, 8, 61, 21), TitleLogo.of(picture).visible)
	}

	@Test
	fun aPictureWithoutAnythingInItOrAroundItStaysWhole() {
		assertEquals(IntRect(0, 0, 80, 31), TitleLogo.of(picture).visible)
		picture.eraseColor(Color.RED)
		assertEquals(IntRect(0, 0, 80, 31), TitleLogo.of(picture).visible)
	}
}
