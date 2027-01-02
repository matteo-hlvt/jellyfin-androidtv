package app.crackflix.tv.login

import android.app.Application
import android.provider.Settings
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.jellyfin.androidtv.di.appModule
import org.jellyfin.androidtv.di.defaultDeviceInfo
import org.jellyfin.androidtv.util.AndroidVersion
import org.jellyfin.sdk.model.DeviceInfo
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.koinApplication
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DeviceIdTest {
	private val application: Application = ApplicationProvider.getApplicationContext()

	@Before
	fun mockVersion() {
		Settings.Secure.putString(application.contentResolver, Settings.Secure.ANDROID_ID, "fixture-tv")
		mockkObject(AndroidVersion)
	}

	@After
	fun restoreVersion() = unmockkObject(AndroidVersion)

	private fun idOn(version: Int): String {
		every { AndroidVersion.sdkInt } returns version
		val app = koinApplication {
			androidContext(application)
			modules(appModule)
		}
		return app.koin.get<DeviceInfo>(defaultDeviceInfo).id.also { app.close() }
	}

	/** Up to Android 7 the TV gives every app the same id, and a server allows one sign-in per person and device. */
	@Test
	fun theOriginalClientOnTheSameTvIsAnotherDevice() {
		assertEquals("fixture-tv+${application.packageName}", idOn(version = 25))
		assertEquals("Every app has an id of its own", "fixture-tv", idOn(version = 26))
	}
}
