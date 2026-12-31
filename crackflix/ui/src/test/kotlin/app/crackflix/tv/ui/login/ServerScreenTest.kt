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
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ServerScreenTest : ScreenTest() {
	private var state by mutableStateOf(
		ServerState(LoginFixtures.frame, LoginFixtures.savedServers, LoginFixtures.found(1), isSearching = true),
	)
	private val events = mutableListOf<String>()
	private val actions = ServerActions(
		onSelect = { events += "select ${it.id}" },
		onRemove = {
			events += "remove ${it.id}"
			state = state.copy(saved = state.saved - it)
		},
		onSearchAgain = { events += "search" },
	)

	private fun show() = showInWindow { ServerScreen(state, actions) }

	private fun update(change: ServerState.() -> ServerState) {
		state = state.change()
		settle()
	}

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
	fun savedAndFoundServers() {
		show()
		assertFocused("servers:home")
		capture("server-list")
		up()
		assertFocused("servers:home")
		down(2)
		assertFocused("servers:found-0")
		select()
		update { copy(connectingId = "found-0") }
		capture("server-connecting")
		down()
		right()
		// "Search again" is disabled while searching.
		assertFocused("actions:enter")
		update { copy(isSearching = false) }
		right()
		assertFocused("actions:search")
		select()
		update { copy(isSearching = true) }
		assertFocused("actions:enter")
		assertEquals(listOf("select found-0", "search"), events)
		assertFalse(back())
	}

	@Test
	fun focusStaysOnItsServerWhileTheListGrows() {
		show()
		down(2)
		update { copy(found = LoginFixtures.found(12)) }
		assertFocused("servers:found-0")
		down(6)
		assertFocused("servers:found-6")
		compose.onNodeWithTag("servers:found-6").assertIsDisplayed()
		capture("server-many")
		down(9)
		assertFocused("actions:enter")
		up()
		assertFocused("servers:found-11")
		compose.onNodeWithTag("servers:found-11").assertIsDisplayed()
		capture("server-many-end")
	}

	@Test
	fun onlySavedServersCanBeRemoved() {
		show()
		down(2)
		press(Key.Menu)
		assertFocused("servers:found-0")
		up()
		holdSelect()
		assertFocused("footer:cancel")
		capture("server-remove")
		right()
		select()
		assertEquals(listOf("remove cabin"), events)
		assertFocused("servers:found-0")
	}

	@Test
	fun firstRun() {
		state = ServerState(LoginFixtures.frame, isSearching = true)
		show()
		assertFocused("actions:enter")
		capture("server-first-run")
		update { copy(isSearching = false) }
		capture("server-none-found")
		update { copy(isOffline = true) }
		capture("server-offline")
		update { copy(isOffline = false, found = LoginFixtures.found(2)) }
		assertFocused("actions:enter")
		up()
		assertFocused("servers:found-0")
	}
}
