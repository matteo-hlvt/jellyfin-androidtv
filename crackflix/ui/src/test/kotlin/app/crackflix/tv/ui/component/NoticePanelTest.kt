package app.crackflix.tv.ui.component

import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Test

class NoticePanelTest : ScreenTest() {
	private var retries = 0

	@Test
	fun takesTheFocusTheContentWouldHaveHad() {
		showInShell(RailDestination.Favorites) {
			BrowsePage(
				title = PageTitle("Favorites", "0 items"),
				tabs = listOf(Tab("movies", "Movies"), Tab("shows", "TV Shows"), Tab("episodes", "Episodes"), Tab("people", "People")),
				selectedTab = "movies",
				toolbar = listOf(ToolbarItem("sort", CrackflixIcons.ArrowDownAZ, "Name")),
				hasPill = false,
			) { scope ->
				NoticePanel(
					Notice(NoticeKind.Offline, "Can't reach your server", "Check that this TV is online, then try again.", "Try again"),
					onExit = scope::leave,
				) { retries++ }
			}
		}
		assertFocused("content:action")
		capture("component-notice")
		select()
		assertEquals(1, retries)
		up()
		assertFocused("tabs:movies")
		right(4)
		assertFocused("toolbar:sort")
		down()
		assertFocused("content:action")
		left()
		assertFocused("rail:Favorites")
		right()
		assertFocused("content:action")
		back()
		assertFocused("rail:Favorites")
	}
}
