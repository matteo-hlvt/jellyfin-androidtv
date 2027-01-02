package app.crackflix.tv.ui.shell

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithText
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.px
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrackflixShellTest : ScreenTest() {
	private var selected by mutableStateOf(RailDestination.Movies)
	private lateinit var messages: MessageHost

	private fun show() = showInWindow {
		CrackflixShell(selected, ProfileBadge("Sander"), isRoot = true, onSelect = {
			railSelections += it
			selected = it
		}) {
			messages = LocalMessageHost.current
			// Every destination is a page of its own, as in the app.
			key(selected) {
				FocusScreen(rememberScreenFocus("page")) {
					val group = rememberFocusGroup("page", listOf("button"))
					Text(
						selected.name,
						CrackflixType.Display,
						Modifier.focusGroup(group, FocusLayout.Row).focusItem(group, "button").pressable {}.size(600.px, 200.px),
					)
				}
			}
		}
	}

	@Test
	fun backGoesFromThePageToTheRailToHomeAndOut() {
		show()
		assertFocused("page:button")
		assertTrue(back())
		assertFocused("rail:Movies")
		assertTrue(back())
		assertEquals(listOf(RailDestination.Home), railSelections)
		assertFocused("rail:Home")
		assertFalse("BACK in the rail on Home must reach the system", back())
	}

	@Test
	fun escapeAndBackspaceNavigateBackOutsideAnEditor() {
		show()
		press(Key.Escape)
		assertFocused("rail:Movies")
		press(Key.Backspace)
		assertFocused("rail:Home")
	}

	@Test
	fun holdingBackGoesOneStep() {
		show()
		assertTrue(back(repeats = 20))
		assertFocused("rail:Movies")
		assertEquals(RailDestination.Movies, selected)
	}

	@Test
	fun movingInTheRailSwitchesPagesAndRightEntersTheSelectedOne() {
		show()
		left()
		assertFocused("rail:Movies")
		down()
		assertEquals(RailDestination.Shows, selected)
		assertFocused("rail:Shows")
		up()
		assertEquals(RailDestination.Movies, selected)
		assertFocused("rail:Movies")
		right()
		assertFocused("page:button")
	}

	@Test
	fun theRailWrapsWithoutOpeningTheProfilePicker() {
		show()
		back()
		up()
		up()
		assertFocused("rail:Search")
		up()
		assertFocused("rail:Profile")
		assertEquals(RailDestination.Search, selected)
		down()
		assertFocused("rail:Search")
		assertEquals(listOf(RailDestination.Home, RailDestination.Search), railSelections)
	}

	@Test
	fun openingAnotherDestinationFocusesItsPage() {
		show()
		back()
		down()
		select()
		assertEquals(listOf(RailDestination.Shows), railSelections)
		assertFocused("page:button")
	}

	@Test
	fun messagesDisappearByThemselvesAndLeaveFocusAlone() {
		show()
		compose.runOnUiThread { messages.show("Added to Friday night") }
		settle(400)
		compose.onNodeWithText("Added to Friday night").assertIsDisplayed()
		assertFocused("page:button")
		capture("shell-message")
		settle(5_000)
		compose.onNodeWithText("Added to Friday night").assertDoesNotExist()
	}
}
