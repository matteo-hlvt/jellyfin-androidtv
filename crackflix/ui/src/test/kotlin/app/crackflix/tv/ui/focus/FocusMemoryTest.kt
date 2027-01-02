package app.crackflix.tv.ui.focus

import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.browse.GridActions
import app.crackflix.tv.ui.browse.LibraryGrid
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.component.BrowsePage
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.GridPlacement
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.component.ToolbarItem
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertTrue
import org.junit.Test

/** Focus must survive everything that happens to a page while someone is looking at it. */
class FocusMemoryTest : ScreenTest() {
	private var items by mutableStateOf<List<MediaCard?>>(Fixtures.library)

	private fun show(direction: LayoutDirection = LayoutDirection.Ltr) = showInShell(RailDestination.Movies, direction = direction) {
		BrowsePage(
			title = PageTitle("Movies", "383 items"),
			tabs = listOf(Tab("library", "Library"), Tab("genres", "Genres")),
			selectedTab = "library",
			toolbar = listOf(ToolbarItem("sort", CrackflixIcons.ArrowDownAZ, "Name")),
			hasPill = false,
		) { scope ->
			val library = LibraryItems(items, Fixtures.letters, mapOf("A" to 0))
			LibraryGrid(library, GridPlacement.posters(), Cards.Poster, scope, GridActions(onOpen = {}))
		}
	}

	@Test
	fun focusReturnsOnlyAfterThePlayerViewIsGone() {
		show()
		right()
		assertFocused("content:alder")
		// During the fragment fade the old grid is still attached when the player gets focus.
		val player = compose.runOnUiThread {
			View(compose.activity).apply {
				isFocusableInTouchMode = true
				compose.activity.addContentView(this, ViewGroup.LayoutParams(100, 100))
				assertTrue(requestFocus())
			}
		}
		settle()
		compose.runOnUiThread { assertTrue("The outgoing grid took focus back", player.hasFocus()) }
		compose.runOnUiThread { (player.parent as ViewGroup).removeView(player) }
		settle()
		assertFocused("content:alder")
		left()
		assertFocused("content:airglow")
	}

	@Test
	fun aRefreshKeepsTheFocusedItem() {
		show()
		right(3)
		assertFocused("content:anchorage-blue")
		items = listOf(Fixtures.card("A New Arrival", "2026", 120)) + Fixtures.library
		settle()
		assertFocused("content:anchorage-blue")
		right()
		assertFocused("content:ashgrove")
	}

	@Test
	fun theNearestSurvivorTakesOverFromARemovedItem() {
		show()
		right(3)
		items = Fixtures.library.filterNot { it.id == "anchorage-blue" }
		settle()
		assertFocused("content:ashgrove")
	}

	@Test
	fun contentThatArrivesLateGetsFocus() {
		items = List(24) { null }
		show()
		assertFocused("screen:page")
		// Keys do nothing until there is something to focus, and never end up in the rail.
		right()
		assertFocused("screen:page")
		items = Fixtures.library
		settle()
		assertFocused("content:airglow")
	}

	@Test
	fun leavingForTheRailAndReturningRestoresTheCard() {
		show()
		right(2)
		down()
		assertFocused("content:blue-hour")
		back()
		assertFocused("rail:Movies")
		down(2)
		right()
		assertFocused("content:blue-hour")
	}

	@Test
	fun rightToLeftLayoutsMirrorTheKeys() {
		show(LayoutDirection.Rtl)
		assertFocused("content:airglow")
		capture("rtl-library")
		left()
		assertFocused("content:alder")
		right()
		assertFocused("content:airglow")
		right()
		assertFocused("rail:Movies")
		left()
		assertFocused("content:airglow")
	}
}
