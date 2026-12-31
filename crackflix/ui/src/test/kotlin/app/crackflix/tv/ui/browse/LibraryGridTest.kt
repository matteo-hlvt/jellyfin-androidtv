package app.crackflix.tv.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import app.crackflix.tv.ui.component.BrowsePage
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.GridPlacement
import app.crackflix.tv.ui.component.Legend
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.component.ToolbarItem
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryGridTest : ScreenTest() {
	private var items by mutableStateOf<List<MediaCard?>>(Fixtures.longLibrary(383))
	private var focusedIndex by mutableIntStateOf(0)
	private val opened = mutableListOf<String>()
	private val shown = mutableListOf<IntRange>()

	private fun show() = showInShell(RailDestination.Movies) {
		BrowsePage(
			title = PageTitle("Movies", "383 items"),
			tabs = listOf(
				Tab("recommended", "Recommended"),
				Tab("library", "Library"),
				Tab("genres", "Genres"),
				Tab("collections", "Collections"),
			),
			selectedTab = "library",
			toolbar = listOf(
				ToolbarItem("sort", CrackflixIcons.ArrowDownAZ, "Name"),
				ToolbarItem("filter", CrackflixIcons.SlidersHorizontal, "Filters", count = 2),
				ToolbarItem("view", CrackflixIcons.LayoutGrid, description = "View"),
			),
			reflection = { items.getOrNull(focusedIndex)?.reflection },
			legend = { Legend("All items · sorted by name (A–Z) · unplayed first", focusedIndex, items.size) },
		) { scope ->
			LibraryGrid(
				library = LibraryItems(items, Fixtures.letters, mapOf("A" to 0, "B" to 6, "C" to 12, "D" to 21, "M" to 200)),
				placement = GridPlacement.posters(),
				metrics = Cards.Poster,
				scope = scope,
				actions = GridActions(
					onFocus = { index, _ -> focusedIndex = index },
					onShow = { shown += it },
					onOpen = { opened += it.id },
				),
			)
		}
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("content:airglow")
		capture("06-movies-library")
	}

	@Test
	fun headerFoldsAwayBelowTheSecondRow() {
		show()
		down()
		right()
		assertFocused("content:blackthorn")
		capture("06-movies-library-row-2")
		down()
		assertFocused("content:cold-open")
		capture("07-movies-library-selected")

		// The first BACK shows the header again without moving focus, the second goes to the rail.
		back()
		assertFocused("content:cold-open")
		capture("07-movies-library-header-restored")
		back()
		assertFocused("rail:Movies")
	}

	@Test
	fun upFromTheFirstRowGoesToTheNearestControl() {
		show()
		up()
		assertFocused("tabs:library")
		down()
		right(7)
		assertFocused("content:ballast")
		up()
		assertFocused("toolbar:filter")
		capture("06-movies-library-toolbar")
		left(2)
		assertFocused("tabs:library")
		left()
		assertFocused("tabs:recommended")
		left()
		assertFocused("rail:Movies")
	}

	@Test
	fun letterIndexJumpsToTheFirstItemOfALetter() {
		show()
		right(8)
		assertFocused("letters:B")
		capture("06-movies-library-letters")
		left()
		assertFocused("content:ballast")
		right()
		down(2)
		assertFocused("letters:D")
		select()
		assertFocused("content:dead-reckoning")
	}

	@Test
	fun jumpsToItemsThatHaveNotLoadedYet() {
		items = Fixtures.longLibrary(383).mapIndexed { index, card -> card.takeIf { index < 48 } }
		show()
		right(8)
		down(11)
		assertFocused("letters:M")
		capture("06-movies-library-letters-end")
		select()
		assertFocused("letters:M")
		capture("06-movies-library-loading")
		compose.runOnUiThread { items = Fixtures.longLibrary(383) }
		settle()
		assertFocused("content:${items[200]?.id}")
	}

	/** Opens the library, of which only [range] has loaded. The rest arrives with [loadRest]. */
	private fun showPartOfALongLibrary(range: IntRange) {
		items = Fixtures.longLibrary(383).mapIndexed { index, card -> card.takeIf { index in range } }
		show()
	}

	private fun loadRest() {
		items = Fixtures.longLibrary(383)
		settle()
	}

	private fun jumpToM() {
		right(8)
		down(11)
		assertFocused("letters:M")
		select()
	}

	@Test
	fun movesWaitForItemsThatHaveNotLoadedYet() {
		val all = Fixtures.longLibrary(383)
		showPartOfALongLibrary(0..18)
		down(2)
		right(2)
		assertFocused("content:${all[18].id}")
		right()
		assertFocused("content:${all[18].id}")
		down()
		assertFocused("content:${all[18].id}")
		loadRest()
		assertFocused("content:${all[26].id}")
	}

	@Test
	fun aPressTowardsItemsThatFailedToLoadAsksForThemAgain() {
		val all = Fixtures.longLibrary(383)
		showPartOfALongLibrary(0..23)
		down(3)
		assertFocused("content:${all[16].id}")
		shown.clear()
		down()
		assertTrue("$shown", shown.any { 24 in it })
		up()
		assertFocused("content:${all[8].id}")
		down(2)
		right()
		assertFocused("content:${all[17].id}")
	}

	@Test
	fun movingUpWaitsForItemsThatHaveNotLoadedYet() {
		val all = Fixtures.longLibrary(383)
		showPartOfALongLibrary(0..47)
		jumpToM()
		items = all.mapIndexed { index, card -> card.takeIf { index in 0..47 || index >= 192 } }
		settle()
		up()
		assertFocused("content:${all[192].id}")
		// The header is folded away, so nothing above the grid may take focus.
		up(2)
		assertFocused("content:${all[192].id}")
		loadRest()
		assertFocused("content:${all[184].id}")
	}

	@Test
	fun aJumpIsForgottenWhenFocusMovesOn() {
		showPartOfALongLibrary(0..47)
		jumpToM()
		up()
		assertFocused("letters:L")
		loadRest()
		assertFocused("letters:L")
	}

	@Test
	fun backTakesAJumpBack() {
		showPartOfALongLibrary(0..47)
		jumpToM()
		back()
		loadRest()
		assertFocused("letters:M")
	}

	@Test
	fun aJumpIsForgottenInTheRail() {
		// To the second row, where the header stays: BACK leads straight to the rail.
		showPartOfALongLibrary(0..7)
		right(8)
		down()
		assertFocused("letters:C")
		select()
		back()
		assertFocused("rail:Movies")
		loadRest()
		assertFocused("rail:Movies")
		right()
		assertFocused("letters:B")
	}

	@Test
	fun aJumpPastTheEndOfAShorterListIsForgotten() {
		showPartOfALongLibrary(0..47)
		jumpToM()
		items = Fixtures.longLibrary(100)
		settle()
		assertFocused("letters:M")
		loadRest()
		assertFocused("letters:M")
	}

	@Test
	fun anItemThatMovesToTheFrontStaysInView() {
		show()
		val front = positionOf("content:${items[0]?.id}")
		down(6)
		val played = items[48]
		assertFocused("content:${played?.id}")
		items = listOf(played) + (items - played)
		settle()
		assertFocused("content:${played?.id}")
		compose.onNodeWithTag("content:${played?.id}").assertIsDisplayed()
		back()
		assertEquals(front, positionOf("content:${played?.id}"))
	}

	@Test
	fun refreshKeepsFocusAndRemovalMovesItToTheNearestItem() {
		show()
		right(2)
		assertFocused("content:amberdown")
		compose.runOnUiThread { items = Fixtures.library.map { it.copy(watched = true) } }
		settle()
		assertFocused("content:amberdown")
		compose.runOnUiThread { items = Fixtures.library.filter { it.id != "amberdown" } }
		settle()
		assertFocused("content:anchorage-blue")
		select()
		assertEquals(listOf("anchorage-blue"), opened)
	}
}
