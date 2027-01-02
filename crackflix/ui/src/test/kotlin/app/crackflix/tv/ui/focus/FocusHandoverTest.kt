package app.crackflix.tv.ui.focus

import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Test

/** Something has focus at any time, whatever pages and dialogs disappear in whatever order. */
class FocusHandoverTest : ScreenTest() {
	private var page by mutableStateOf("first")
	private var dialogs by mutableIntStateOf(0)

	@Composable
	private fun Buttons(id: String) {
		val group = rememberFocusGroup(id, listOf("a", "b"))
		Row(Modifier.focusGroup(group, FocusLayout.Row)) {
			SecondaryButton("A", group, "a") {}
			SecondaryButton("B", group, "b") {}
		}
	}

	/** A page with dialogs of its own, which open on top of each other. */
	@Composable
	private fun Page(id: String) {
		FocusScreen(rememberScreenFocus(id)) {
			Buttons(id)
			if (id == "first") repeat(dialogs) { index -> Dialog("Dialog", onDismiss = {}, entry = "dialog$index") { Buttons("dialog$index") } }
		}
	}

	private fun show(dialogs: Int) {
		showInShell(RailDestination.Movies) { key(page) { Page(page) } }
		right()
		assertFocused("first:b")
		repeat(dialogs) {
			this.dialogs++
			settle()
			assertFocused("dialog$it:a")
		}
	}

	/** Changes something and lets only one frame pass. */
	private fun change(block: () -> Unit) {
		compose.mainClock.autoAdvance = false
		compose.runOnUiThread(block)
		compose.mainClock.advanceTimeByFrame()
	}

	private fun assertSecondPageHasFocus() {
		compose.mainClock.autoAdvance = true
		settle()
		assertFocused("second:a")
		right()
		assertFocused("second:b")
	}

	@Test
	fun aPageThatArrivesUnderADialogGetsFocus() {
		show(dialogs = 1)
		page = "second"
		assertSecondPageHasFocus()
	}

	@Test
	fun aPageThatArrivesUnderTwoDialogsGetsFocus() {
		show(dialogs = 2)
		page = "second"
		assertSecondPageHasFocus()
	}

	@Test
	fun aPageThatArrivesAsTheDialogClosesGetsFocus() {
		show(dialogs = 1)
		change {
			dialogs = 0
			page = "second"
		}
		assertSecondPageHasFocus()
	}

	@Test
	fun aPageThatArrivesWhileADialogIsClosingGetsFocus() {
		show(dialogs = 0)
		for (frames in 1..3) {
			page = "first"
			settle()
			dialogs = 1
			settle()
			assertFocused("dialog0:a")
			change { dialogs = 0 }
			repeat(frames - 1) { compose.mainClock.advanceTimeByFrame() }
			change { page = "second" }
			assertSecondPageHasFocus()
		}
	}

	@Test
	fun closingTwoDialogsReturnsToThePage() {
		show(dialogs = 2)
		change { dialogs = 0 }
		compose.mainClock.autoAdvance = true
		settle()
		assertFocused("first:b")
	}
}
