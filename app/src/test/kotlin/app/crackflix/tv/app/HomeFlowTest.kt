package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.isDialog
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.userData
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.format.DateTimeFormatter

class HomeFlowTest : AppTest() {
	@Test
	fun homeShowsTheLibraryOfTheProfile() {
		jellyfin.resume = listOf(id(1001), id(5003))
		jellyfin.nextUp = listOf(id(5024))
		jellyfin.watched[jellyfin.userA.id to id(1001)] = userData(position = 30 * TicksPerMinute)
		openApp()
		waitForText("Continue watching")
		waitForFocus("row-resume:${id(1001)}")
		capture("app-home")

		press(KEYCODE_DPAD_RIGHT)
		assertEquals("row-resume:${id(5003)}", focused)
		press(KEYCODE_DPAD_DOWN)
		assertEquals("row-next-up:${id(5024)}", focused)
		press(KEYCODE_DPAD_DOWN)
		waitForText("Recently added Movies")
		capture("app-home-latest")
	}

	@Test
	fun whatIsOnNowSaysOnWhichChannel() {
		jellyfin.onNow = listOf(item(800, BaseItemKind.PROGRAM, "News").copy(channelId = id(801), channelName = "Channel 4"))
		openApp(jellyfin.userB)
		waitForText("On now")
		waitForText("Channel 4")
	}

	@Test
	fun theScreensaverWaitsForAsLongAsTheRemoteIsUsed() {
		openApp()
		waitForText("Recently added Movies")
		val screensaver = koin<InteractionTrackerViewModel>()
		val patience = koin<UserPreferences>()[UserPreferences.screensaverInAppTimeout]
		press(KEYCODE_DPAD_RIGHT)
		settle(patience * 3 / 4)
		press(KEYCODE_DPAD_RIGHT)
		settle(patience * 3 / 4)
		assertFalse(screensaver.visible.value)
		settle(patience / 2)
		assertTrue(screensaver.visible.value)
	}

	@Test
	fun theScreensaverShowsATitleNextToTheClockWithTheDate() {
		val logo = mapOf(ImageType.PRIMARY to "p", ImageType.LOGO to "l")
		jellyfin.library.movies.replaceAll { it.copy(imageTags = logo) }
		jellyfin.library.series.replaceAll { it.copy(imageTags = logo) }
		openApp()
		waitForText("Recently added Movies")
		settle(koin<UserPreferences>()[UserPreferences.screensaverInAppTimeout])

		val titles = (jellyfin.library.movies + jellyfin.library.series).map { it.name }
		val descriptions = { inScreensaver().flatMap { it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() } }
		waitFor("the logo of a title") { descriptions().any { it in titles } }
		val today = DateTimeFormatter.ofPattern("EEEE d MMMM").format(LocalDate.now())
		assertTrue("${descriptions()}", descriptions().any { it.startsWith(today) })
	}

	/** What the window on top shows. */
	private fun inScreensaver() = compose.onAllNodes(hasAnyAncestor(isDialog())).fetchSemanticsNodes()
}
