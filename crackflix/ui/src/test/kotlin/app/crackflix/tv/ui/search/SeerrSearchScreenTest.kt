package app.crackflix.tv.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.ChipTone
import org.junit.Assert.assertEquals
import org.junit.Test

class SeerrSearchScreenTest : ScreenTest() {
	private var state by mutableStateOf(SearchFixtures.seerr)
	private val events = mutableListOf<String>()
	private val actions = SeerrSearchActions(
		SearchActions(
			onQueryChange = { state = state.copy(search = state.search.copy(query = it)) },
			onTopAction = { top, action -> events += "$action:${top.card.id}" },
			onNotice = { events += "notice" },
		),
		onSelectTab = { events += "tab:$it" },
	)

	private fun show(search: SearchState = state.search, title: PageTitle = state.title) {
		state = state.copy(title = title, search = search)
		showInShell(RailDestination.Seerr) { SeerrSearchScreen(state, actions) }
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("content:A")
		down(3)
		right()
		assertFocused("content:T")
		capture("25-seerr-search")
	}

	@Test
	fun tabsAreAboveEverything() {
		show()
		up(3)
		assertFocused("tabs:search")
		select()
		right(2)
		select()
		assertEquals(listOf("tab:movies"), events)
		down()
		assertFocused("content:A")
		right(6)
		assertFocused("top-result:request")
		select()
		down()
		assertFocused("row-others:salt-of-the-earth")
		right(3)
		capture("25-seerr-search-results")
		up(2)
		assertFocused("tabs:search")
		assertEquals(listOf("tab:movies", "request:the-salt-path"), events)
	}

	@Test
	fun requestedTitleOnlyOffersItsDetails() {
		val requested = SearchFixtures.saltPath.copy(
			actions = listOf(
				DetailAction("request", "Requested", CrackflixIcons.Clock, DetailAction.Style.Primary, enabled = false),
				DetailAction("details", "Details", CrackflixIcons.Info, DetailAction.Style.Secondary),
			),
		)
		show(state.search.copy(content = SearchContent.Results("salt", requested, listOf(SearchFixtures.others, SearchFixtures.discover))))
		right(6)
		assertFocused("top-result:details")
		left()
		assertFocused("content:F")
		right()
		down(2)
		assertFocused("row-discover:salt-of-the-earth")
		capture("25-seerr-search-scrolled")
	}

	@Test
	fun signedOutReplacesTheResults() {
		val notice = Notice(NoticeKind.Locked, "Sign in to Seerr", "Connect your account to search and request titles.", "Sign in")
		show(
			SearchState(content = SearchContent.Blocked(notice)),
			PageTitle("Search", detail = "Seerr", status = "Signed out", statusTone = ChipTone.Amber),
		)
		right(6)
		assertFocused("results:action")
		capture("25-seerr-search-signed-out")
		select()
		assertEquals(listOf("notice"), events)
	}
}
