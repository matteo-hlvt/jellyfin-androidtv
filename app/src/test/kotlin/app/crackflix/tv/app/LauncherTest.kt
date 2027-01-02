package app.crackflix.tv.app

import android.app.Application
import android.graphics.Bitmap
import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.graphics.drawable.toBitmap
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

/** What the launcher and the settings of a TV show of the app. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class LauncherTest {
	private val context = ApplicationProvider.getApplicationContext<Application>()

	@Test
	fun theNameIsCrackflix() {
		assertEquals("CRACKFLIX", context.packageManager.getApplicationLabel(context.applicationInfo))
	}

	@Test
	fun theBannerHasTheSizeOfALauncherTile() {
		val banner = context.getDrawable(context.applicationInfo.banner)!!.toBitmap()
		assertEquals("at xhdpi", 320 to 180, banner.width to banner.height)
		save("app-launcher-banner", banner)
	}

	@Test
	fun theIconIsAdaptive() {
		// Robolectric's package manager answers with a stand-in
		val icon = context.getDrawable(context.applicationInfo.icon)!!
		assertTrue(icon is AdaptiveIconDrawable)
		save("app-launcher-icon", icon.toBitmap(320, 320))
	}

	private fun save(name: String, picture: Bitmap) {
		val file = File("build/screenshots/$name.png")
		file.parentFile!!.mkdirs()
		file.outputStream().use { picture.compress(Bitmap.CompressFormat.PNG, 100, it) }
	}
}
