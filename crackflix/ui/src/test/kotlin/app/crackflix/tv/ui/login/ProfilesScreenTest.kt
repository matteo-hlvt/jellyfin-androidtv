package app.crackflix.tv.ui.login

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ProfilesScreenTest : ScreenTest() {
	private var state by mutableStateOf(
		ProfilesState(LoginFixtures.frame, LoginFixtures.server, LoginFixtures.profiles, code = LoginFixtures.code("482917")),
	)
	private val events = mutableListOf<String>()
	private val actions = ProfilesActions(
		onChangeServer = { events += "server" },
		onSelect = { events += "select ${it.id}" },
		onRemove = {
			events += "remove ${it.id}"
			state = state.copy(profiles = state.profiles?.minus(it))
		},
		onAddAccount = { events += "add" },
		onNoticeAction = { events += "notice" },
		onBack = { events += "back" },
	)

	private fun show() = showInWindow { ProfilesScreen(state, actions) }

	/** Holds select for a second, with the repeated presses a remote sends meanwhile. */
	@OptIn(ExperimentalTestApi::class)
	private fun holdSelect() {
		compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
		compose.mainClock.advanceTimeBy(1_000)
		compose.onRoot().performKeyInput {
			advanceEventTime(1_000)
			keyUp(Key.DirectionCenter)
		}
		settle()
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("profiles:sander")
		capture("02-login-profiles")
	}

	@Test
	fun movesBetweenServerProfilesAndAccount() {
		show()
		left()
		assertFocused("profiles:sander")
		right(3)
		assertFocused("profiles:kids")
		up()
		assertFocused("server:change")
		up()
		assertFocused("server:change")
		down()
		assertFocused("profiles:kids")
		select()
		down()
		assertFocused("add-account:open")
		capture("02-login-add-account")
		left()
		right()
		down()
		assertFocused("add-account:open")
		select()
		up()
		assertFocused("profiles:kids")
		assertTrue(back())
		assertEquals(listOf("select kids", "add", "back"), events)
	}

	@Test
	fun removingAsksFirstAndKeepsFocusInTheRow() {
		show()
		right()
		press(Key.Menu)
		assertFocused("list:remove")
		capture("02-login-profile-options")
		select()
		assertFocused("footer:cancel")
		capture("02-login-profile-remove")
		back()
		assertFocused("profiles:maya")

		holdSelect()
		assertFocused("list:remove")
		select()
		right()
		select()
		assertEquals(listOf("remove maya"), events)
		assertFocused("profiles:kids")
	}

	@Test
	fun manyProfilesScroll() {
		state = state.copy(
			profiles = List(14) { SavedProfile("p$it", if (it % 3 == 0) "Alexandrina Featherstonehaugh $it" else "Guest $it", hue = it * 47 % 360) },
			openingId = "p6",
		)
		show()
		capture("02-login-many")
		right(6)
		assertFocused("profiles:p6")
		capture("02-login-many-middle")
		right(9)
		assertFocused("profiles:p13")
		compose.onNodeWithTag("profiles:p13").assertIsDisplayed()
		capture("02-login-many-end")
	}

	@Test
	fun loadingThenProfiles() {
		state = state.copy(profiles = null, code = QuickConnectCode.Loading)
		show()
		capture("02-login-loading")
		state = state.copy(profiles = LoginFixtures.profiles)
		settle()
		assertFocused("profiles:sander")
	}

	@Test
	fun emptyAndFailed() {
		state = state.copy(profiles = emptyList(), code = QuickConnectCode.Unavailable)
		show()
		assertFocused("add-account:open")
		capture("02-login-empty")
		up()
		assertFocused("server:change")

		state = state.copy(
			profiles = null,
			notice = Notice(NoticeKind.Error, "Couldn't read the profiles", "Try again in a moment.", "Try again"),
		)
		settle()
		down()
		assertFocused("profiles:action")
		capture("02-login-error")
		select()
		down()
		assertFocused("add-account:open")
		assertEquals(listOf("notice"), events)
	}
}
