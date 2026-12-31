package app.crackflix.tv.ui.browse

import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class CategoryScreenTest : ScreenTest() {
	private val tabs = mutableListOf<LibraryTab>()

	private fun show(state: CategoryState = BrowseFixtures.action, direction: LayoutDirection = LayoutDirection.Ltr) =
		showInShell(RailDestination.Movies, isRoot = false, direction = direction) {
			CategoryScreen(state, CategoryActions(onSelectTab = { tabs += it }))
		}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("content:afterburn")
		capture("09-movies-action")
		right(8)
		assertFocused("letters:B")
		left()
		up()
		assertFocused("toolbar:filter")
		left(2)
		assertFocused("tabs:Genres")
		select()
		assertEquals(listOf(LibraryTab.Genres), tabs)
	}

	@Test
	fun backLeavesThePageOnceTheHeaderIsShown() {
		show()
		down(2)
		assertEquals(true, back())
		assertFocused("content:cinder")
		assertFalse(back())
	}

	@Test
	fun rightToLeft() {
		show(direction = LayoutDirection.Rtl)
		left()
		assertFocused("content:airglow")
		capture("09-movies-action-rtl")
	}

	@Test
	fun emptyCategory() {
		show(CategoryState("Studio Harbour", BrowseFixtures.action.type, BrowseListing(BrowseContent.Items(LibraryItems()))))
		assertFocused("content:action")
		capture("browse-empty-category")
	}
}
