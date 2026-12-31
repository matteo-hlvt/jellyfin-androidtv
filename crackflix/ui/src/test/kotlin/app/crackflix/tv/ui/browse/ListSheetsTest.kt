package app.crackflix.tv.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class ListSheetsTest : ScreenTest() {
	private var state by mutableStateOf(BrowseFixtures.movieLibrary)
	private val views = mutableListOf<String>()

	private fun show(listing: BrowseListing = BrowseFixtures.movieLibrary.listing) {
		state = BrowseFixtures.movieLibrary.copy(listing = listing)
		val actions = BrowseActions(
			onSort = { sort ->
				val items = Fixtures.library.let { if (sort.isDescending) it.reversed() else it }
				state = state.copy(listing = state.listing.copy(sort = sort, content = BrowseFixtures.items(items)))
			},
			onFilter = { filter ->
				val items = Fixtures.library.filter { filter.toggles.none { toggle -> toggle.isOn } || !it.watched }
					.filter { filter.groups.all { group -> group.selected.isEmpty() } }
				state = state.copy(
					listing = state.listing.copy(filter = filter.copy(resultCount = items.size), content = BrowseFixtures.items(items)),
				)
			},
			onView = { group, choice -> views += "$group=$choice" },
		)
		showInShell(RailDestination.Movies) { LibraryScreen(state, LibraryActions(list = actions)) }
		up()
		right(3)
		assertFocused("toolbar:sort")
	}

	@Test
	fun sortStartsTheListAgainFromTheTop() {
		show()
		select()
		assertFocused("list:name")
		capture("browse-sort")
		down()
		select()
		assertFocused("toolbar:sort")
		assertEquals("added", state.listing.sort?.selected)
		assertEquals(true, state.listing.sort?.isDescending)
		capture("browse-sorted-by-date")
		down()
		right()
		assertFocused("content:driftwood")
	}

	@Test
	fun directionIsBelowTheFieldsAndBackChangesNothing() {
		show()
		select()
		down(6)
		assertFocused("footer:ascending")
		up()
		assertFocused("list:random")
		down(2)
		assertFocused("footer:descending")
		capture("browse-sort-direction")
		back()
		assertFocused("toolbar:sort")
		assertFalse(state.listing.sort!!.isDescending)
		select()
		down(7)
		select()
		assertEquals("name", state.listing.sort?.selected)
		assertEquals(true, state.listing.sort?.isDescending)
	}

	@Test
	fun filtersApplyAtOnceAndCanBeCleared() {
		show(BrowseFixtures.movieLibrary.listing.copy(filter = BrowseFixtures.filter))
		right()
		select()
		assertFocused("list:unwatched")
		select()
		assertFocused("list:unwatched")
		capture("browse-filters")
		down(5)
		// The last group has nothing to choose from, so it is skipped.
		assertFocused("footer:show")
		left()
		assertFocused("footer:clear")
		select()
		assertFocused("footer:show")
		assertEquals(0, state.listing.filter?.activeCount)
		select()
		assertFocused("toolbar:filter")
	}

	@Test
	fun groupsWithSeveralChoicesStayOpen() {
		show(BrowseFixtures.movieLibrary.listing.copy(filter = BrowseFixtures.filter))
		right()
		select()
		down(2)
		select()
		assertFocused("list:\u0000none")
		down(2)
		select()
		down()
		select()
		assertFocused("list:comedy")
		capture("browse-filter-genres")
		down(13)
		assertFocused("footer:done")
		select()
		assertFocused("list:genre")
		assertEquals(setOf("animation", "comedy"), state.listing.filter?.groups?.first()?.selected)
		capture("browse-filters-no-results")
		back()
		assertFocused("toolbar:filter")
		capture("browse-no-results")
		down()
		assertFocused("content:action")
		select()
		assertFocused("content:airglow")
		assertEquals(0, state.listing.filter?.activeCount)
	}

	@Test
	fun groupsWithOneChoiceCloseAtOnce() {
		show(BrowseFixtures.movieLibrary.listing.copy(filter = BrowseFixtures.filter))
		right()
		select()
		down(4)
		select()
		down()
		select()
		assertFocused("list:resolution")
		assertEquals(setOf("4k"), state.listing.filter?.groups?.get(2)?.selected)
		select()
		select()
		assertEquals(emptySet<String>(), state.listing.filter?.groups?.get(2)?.selected)
	}

	@Test
	fun viewGoesStraightToItsOnlyGroup() {
		show()
		right(2)
		select()
		assertFocused("list:6")
		capture("browse-view")
		select()
		assertEquals(listOf("columns=6"), views)
		assertFocused("toolbar:view")
	}

	@Test
	fun viewListsItsGroupsWhenThereAreSeveral() {
		val titles = ChoiceGroup("titles", "Titles under posters", listOf(Choice("on", "Show"), Choice("off", "Hide")), setOf("on"))
		show(BrowseFixtures.movieLibrary.listing.copy(view = BrowseFixtures.view + titles))
		right(2)
		select()
		down()
		assertFocused("list:titles")
		capture("browse-view-groups")
		select()
		down()
		select()
		assertEquals(listOf("titles=off"), views)
		assertFocused("list:titles")
		back()
		assertFocused("toolbar:view")
	}
}
