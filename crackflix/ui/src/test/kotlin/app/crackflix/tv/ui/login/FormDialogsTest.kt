package app.crackflix.tv.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import app.crackflix.tv.ui.shell.CrackflixWindow
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FormDialogsTest : ScreenTest() {
	private var server by mutableStateOf(ServerState(LoginFixtures.frame, isSearching = true))
	private var quickConnect by mutableStateOf(
		QuickConnectState(LoginFixtures.frame, LoginFixtures.server, QuickConnectCode.Unavailable, offersPassword = true),
	)
	private val events = mutableListOf<String>()

	private fun showServers() = showInWindow {
		ServerScreen(server, ServerActions(onConnect = { events += it }, onCancelConnect = { events += "cancel" }))
	}

	private fun showQuickConnect() = showInWindow {
		QuickConnectScreen(
			quickConnect,
			QuickConnectActions(
				onUsePassword = { quickConnect = quickConnect.copy(passwordSignIn = PasswordSignIn()) },
				onSignIn = { user, password -> events += "$user/$password" },
				onCancelSignIn = { quickConnect = quickConnect.copy(passwordSignIn = null) },
			),
		)
	}

	private fun signIn(status: FormStatus) {
		quickConnect = quickConnect.copy(passwordSignIn = quickConnect.passwordSignIn?.copy(status = status))
		settle()
	}

	private fun topOf(tag: String) = compose.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.top

	private fun type(tag: String, text: String) {
		compose.onNodeWithTag(tag).performTextInput(text)
		settle()
	}

	@Test
	fun addressIsCheckedAndCorrected() {
		showServers()
		select()
		assertFocused("fields:address")
		capture("server-address")
		down()
		// Nothing to connect to yet.
		right()
		assertFocused("footer:cancel")
		up()
		type("fields:address", " tv.example.com ")
		down()
		assertFocused("footer:submit")
		select()
		assertEquals(listOf("tv.example.com"), events)

		server = server.copy(addressStatus = FormStatus.Checking)
		settle()
		assertFocused("footer:cancel")
		capture("server-address-checking")
		server = server.copy(addressStatus = FormStatus.Failed("There is no Jellyfin server at tv.example.com. Check the spelling and the port."))
		settle()
		assertFocused("fields:address")
		capture("server-address-failed")
		compose.onNodeWithTag("fields:address").performImeAction()
		settle()
		assertTrue(back())
		assertFocused("actions:enter")
		assertEquals(listOf("tv.example.com", "tv.example.com", "cancel"), events)
	}

	@Test
	fun passwordWithTheRemote() {
		showQuickConnect()
		select()
		assertFocused("fields:user")
		capture("password")
		type("fields:user", "sander")
		compose.onNodeWithTag("fields:user").performImeAction()
		settle()
		assertFocused("fields:password")
		type("fields:password", "correct horse")
		capture("password-filled")
		down()
		assertFocused("fields:reveal")
		select()
		capture("password-revealed")
		down()
		assertFocused("footer:submit")
		select()
		assertEquals(listOf("sander/correct horse"), events)
		signIn(FormStatus.Checking)
		assertFocused("footer:cancel")
		signIn(FormStatus.Failed("The user name or password is not correct."))
		assertFocused("fields:password")
		capture("password-failed")
		up()
		assertFocused("fields:user")
		compose.onNodeWithTag("fields:user").assertTextContains("sander")
		back()
		assertFocused("code:code")
	}

	@Test
	fun expiredProfileOnlyAsksForThePassword() {
		quickConnect = quickConnect.copy(passwordSignIn = PasswordSignIn("Maya"))
		showQuickConnect()
		assertFocused("fields:password")
		capture("password-again")
		compose.onNodeWithTag("fields:password").performImeAction()
		settle()
		// Accounts without a password exist.
		assertEquals(listOf("Maya/"), events)
	}

	@OptIn(ExperimentalComposeUiApi::class)
	@Test
	fun keyboardOpensOnSelectAndMovesOn() {
		var sessions = 0
		showInWindow {
			InterceptPlatformTextInput({ request, next ->
				sessions++
				try {
					next.startInputMethod(request)
				} finally {
					sessions--
				}
			}) {
				// A window of its own, so its dialogs are inside the interception too.
				CrackflixWindow { QuickConnectScreen(quickConnect, QuickConnectActions()) }
			}
		}
		quickConnect = quickConnect.copy(passwordSignIn = PasswordSignIn())
		settle()
		assertFocused("fields:user")
		assertEquals("opens on focus", 0, sessions)
		val fieldTop = topOf("fields:user")
		select()
		assertEquals("opens on select", 1, sessions)
		assertTrue("moves up although nothing reports the size of the keyboard", topOf("fields:user") < fieldTop - 100)
		compose.runOnUiThread {
			val insets = WindowInsetsCompat.Builder().setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, 700)).build()
			ViewCompat.dispatchApplyWindowInsets(compose.activity.window.decorView, insets)
		}
		type("fields:user", "sander")
		assertTrue("stays above the keyboard", topOf("fields:user") < fieldTop - 100)
		capture("password-keyboard")
		compose.onNodeWithTag("fields:user").performImeAction()
		settle()
		assertFocused("fields:password")
		assertEquals("stays open for the next field", 1, sessions)
		down()
		assertFocused("fields:reveal")
		assertEquals("closes when focus leaves", 0, sessions)
		up()
		assertFocused("fields:password")
		assertEquals("stays closed on the way back", 0, sessions)
	}

	@Test
	fun cursorKeysStayInTheField() {
		showQuickConnect()
		select()
		left()
		type("fields:user", "saner")
		left(2)
		type("fields:user", "d")
		right(5)
		type("fields:user", "s")
		assertFocused("fields:user")
		compose.onNodeWithTag("fields:user").assertTextContains("sanders")
	}
}
