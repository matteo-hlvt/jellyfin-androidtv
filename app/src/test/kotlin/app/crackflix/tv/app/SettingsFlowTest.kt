package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import androidx.compose.ui.test.hasText
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsFlowTest : AppTest() {
	private fun openSettings() {
		openApp()
		waitForText("Recently added Movies")
		waitFor("the first card") { focused?.startsWith("row-") == true }
		press(KEYCODE_BACK)
		repeat(6) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("sections:Appearance")
	}

	private fun isOnScreen(text: String) = compose.onAllNodes(hasText(text)).fetchSemanticsNodes().isNotEmpty()

	@Test
	fun everySectionHasSomethingToShow() {
		openSettings()
		waitForText("Ambient backdrop light")
		capture("app-settings-appearance")
		press(KEYCODE_DPAD_DOWN)
		waitForText("Row 1")
		capture("app-settings-home")
		press(KEYCODE_DPAD_DOWN)
		waitForText("Play next episode automatically")
		capture("app-settings-playback")
		press(KEYCODE_DPAD_DOWN)
		waitForText("Text size")
		capture("app-settings-subtitles")
		press(KEYCODE_DPAD_DOWN)
		waitForText("Requests aren’t available")
		capture("app-settings-requests")
		press(KEYCODE_DPAD_DOWN)
		waitForText("Check the connection")
		capture("app-settings-server")
		press(KEYCODE_DPAD_DOWN)
		waitForText("Artwork cache")
		capture("app-settings-advanced")
		press(KEYCODE_DPAD_DOWN)
		waitForText("PLAYER CORE")
		waitForText("Updates & About")
		waitForText("Open-source licences")
		assertEquals("sections:Update", focused)
		press(KEYCODE_DPAD_DOWN)
		assertEquals("sections:Update", focused)
		capture("app-settings-update")
		press(KEYCODE_DPAD_RIGHT)
		waitForFocus("pane:licences")
		capture("app-settings-about")
	}

	@Test
	fun homeShowsTheRowsThatWereChosen() {
		openSettings()
		press(KEYCODE_DPAD_DOWN)
		waitForText("Row 1")
		press(KEYCODE_DPAD_RIGHT)
		waitForFocus("pane:home-row-0")
		// The seventh row holds what was added last.
		repeat(6) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
		capture("app-settings-home-choice")
		repeat(9) { press(KEYCODE_DPAD_DOWN) }
		press(KEYCODE_DPAD_CENTER)
		waitFor("the row to change") { jellyfin.settings[jellyfin.userA.id]?.get("homesection6") == "none" }

		// Back to the list, to the rail, and Home.
		press(KEYCODE_BACK, KEYCODE_BACK, KEYCODE_BACK)
		waitForText("Libraries")
		waitFor("the rows to change") { !isOnScreen("Recently added Movies") }
	}

	@Test
	fun theLookChangesRightAway() {
		openSettings()
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		capture("app-settings-light")
		assertEquals("pane:accent-Green", focused)
		press(KEYCODE_BACK, KEYCODE_BACK, KEYCODE_BACK)
		waitForText("Recently added Movies")
		capture("app-home-light")
	}

	@Test
	fun theOriginalSettingsOpenOnTop() {
		openSettings()
		repeat(6) { press(KEYCODE_DPAD_DOWN) }
		waitForText("More settings")
		press(KEYCODE_DPAD_RIGHT)
		waitForFocus("pane:bitrate")
		// To the side of a switch is the second column. On a value it is the next one.
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT)
		repeat(5) { if (focused != "pane:original-settings") press(KEYCODE_DPAD_DOWN) }
		waitForFocus("pane:original-settings")
		press(KEYCODE_DPAD_CENTER)
		waitForText("Customization")
		capture("app-settings-original")

		press(KEYCODE_BACK)
		waitForFocus("pane:original-settings")
		press(KEYCODE_BACK)
		assertEquals("sections:Advanced", focused)
	}

	@Test
	fun signingOutForgetsTheProfileOnTheTvAndTheServer() {
		openSettings()
		repeat(5) { press(KEYCODE_DPAD_DOWN) }
		waitForText("Sign out")
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN)
		assertEquals("pane:sign-out", focused)
		press(KEYCODE_DPAD_CENTER)
		waitForText("Sign out on this TV?")
		capture("app-settings-sign-out")
		assertNotNull("Nothing happens before the answer", koin<SessionRepository>().currentSession.value)

		// The dialog starts on the safe answer.
		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		if (koin<SessionRepository>().currentSession.value != null) press(KEYCODE_DPAD_LEFT, KEYCODE_DPAD_UP, KEYCODE_DPAD_CENTER)
		assertNull(koin<SessionRepository>().currentSession.value)
		assertEquals(StartupActivity::class.java.name, nextActivity)
		val stored = koin<AuthenticationStore>().getUser(jellyfin.serverId, jellyfin.userA.id)
		assertNotNull("The profile stays in the list", stored)
		assertNull("Its sign-in does not", stored!!.accessToken)
		val end = System.currentTimeMillis() + 5_000
		while ("POST /Sessions/Logout" !in jellyfin.requests && System.currentTimeMillis() < end) Thread.sleep(20)
		assertTrue(jellyfin.requests.toString(), "POST /Sessions/Logout" in jellyfin.requests)
	}
}
