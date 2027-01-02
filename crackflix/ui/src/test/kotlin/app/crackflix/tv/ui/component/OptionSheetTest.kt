package app.crackflix.tv.ui.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OptionSheetTest : ScreenTest() {
	private var isOpen by mutableStateOf(false)
	private val chosen = mutableListOf<String>()

	private fun show(options: List<Option>, selected: Set<String>? = null, footer: Boolean = false) = showInShell(RailDestination.Movies) {
		BrowsePage(
			title = PageTitle("Movies", "383 items"),
			tabs = listOf(Tab("library", "Library"), Tab("genres", "Genres")),
			selectedTab = "library",
			toolbar = listOf(
				ToolbarItem("sort", CrackflixIcons.ArrowDownAZ, "Name"),
				ToolbarItem("filter", CrackflixIcons.SlidersHorizontal, "Filters"),
			),
			onToolbar = { isOpen = true },
		) { scope ->
			val group = rememberGridGroup(Fixtures.library)
			MediaGrid(Fixtures.library, group, GridPlacement.posters(), Cards.Poster, header = scope.header, onExit = scope::leave) {}
		}
		if (isOpen) {
			OptionSheet(
				title = "Sort by",
				kicker = "Movies",
				options = options,
				selected = selected,
				onSelect = { chosen += it },
				onDismiss = { isOpen = false },
				footer = if (footer) {
					{ focus ->
						val buttons = rememberFooterGroup()
						DialogFooter(buttons, note = "383 of 383 items", onExit = { focus.focus("list") }) {
							SecondaryButton("Clear", buttons, "clear") { chosen += "clear" }
							PrimaryButton("Show items", buttons, "apply") { chosen += "apply" }
						}
					}
				} else {
					null
				},
			)
		}
	}

	private fun openSheet() {
		up()
		right(2)
		assertFocused("toolbar:sort")
		select()
	}

	@Composable
	private fun rememberFooterGroup() = rememberFocusGroup("footer", listOf("clear", "apply"), initialKey = "apply")

	private val sortOptions = listOf(
		Option("name", "Name", value = "A–Z", icon = CrackflixIcons.ArrowDownAZ),
		Option("added", "Date added", icon = CrackflixIcons.CalendarPlus),
		Option("rating", "Community rating", detail = "From viewers on TMDB", icon = CrackflixIcons.Star),
		Option("critics", "Critics rating", icon = CrackflixIcons.Award, enabled = false),
		Option("runtime", "Runtime", icon = CrackflixIcons.Clock),
	)

	@Test
	fun opensOnTheFirstRowAndGivesFocusBack() {
		show(sortOptions, setOf("added"), footer = true)
		openSheet()
		assertFocused("list:name")
		capture("component-option-sheet")
		// The disabled row is skipped, and the rail cannot be reached from here.
		down(3)
		assertFocused("list:runtime")
		left()
		assertFocused("list:runtime")
		down()
		assertFocused("footer:apply")
		left()
		assertFocused("footer:clear")
		capture("component-option-sheet-footer")
		up()
		assertFocused("list:runtime")
		select()
		assertEquals(listOf("runtime"), chosen)
		assertTrue(back())
		assertFalse(isOpen)
		assertFocused("toolbar:sort")
	}

	@Test
	fun longListsScrollWithFocus() {
		show(List(40) { Option("option-$it", "Option ${it + 1}") }, setOf("option-2", "option-30"))
		openSheet()
		assertFocused("list:option-0")
		down(12)
		assertFocused("list:option-12")
		capture("component-option-sheet-scrolled")
		down(30)
		assertFocused("list:option-39")
		capture("component-option-sheet-end")
		up(39)
		assertFocused("list:option-0")
	}
}
