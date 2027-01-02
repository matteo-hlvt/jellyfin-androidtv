package app.crackflix.tv.ui.seerr.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SeerrScreenTest : ScreenTest() {
	private var state by mutableStateOf(SeerrFixtures.state(SeerrTab.Discover))
	private val opened = mutableListOf<String>()
	private val rowEnds = mutableListOf<String>()
	private var shown = 0..0
	private var searches = 0
	private var retries = 0

	private val actions = SeerrActions(
		onSearch = { searches++ },
		onSelectTab = { state = SeerrFixtures.state(it) },
		list = BrowseActions(
			onShow = { shown = it },
			onRowEnd = { row: MediaRow -> rowEnds += row.id },
			onOpen = { opened += it.id },
			onSort = { state = state.copy(listing = state.listing.copy(sort = it)) },
			onFilter = { state = state.copy(listing = state.listing.copy(filter = it)) },
			onRetry = { retries++ },
		),
		onRequestFilter = { filter ->
			val cards = SeerrFixtures.requests.filter { filter == RequestFilter.All || it.status == RequestStatusOf[filter] }
			state = state.copy(requestFilter = filter, listing = BrowseListing(SeerrFixtures.items(cards)))
		},
	)

	private fun show(
		tab: SeerrTab,
		content: BrowseContent? = null,
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
	) {
		state = SeerrFixtures.state(tab).let { if (content == null) it else it.copy(listing = it.listing.copy(content = content)) }
		showInShell(RailDestination.Seerr, appearance = appearance, direction = direction) { SeerrScreen(state, actions) }
	}

	@Test
	fun discoverMatchesTheDesign() {
		show(SeerrTab.Discover)
		assertFocused("row-trending:lead")
		capture("23-seerr-discover")
	}

	@Test
	fun discoverRowsKeepTheirPlaceAndAskForMoreAtTheirEnd() {
		show(SeerrTab.Discover)
		left()
		assertFocused("rail:Seerr")
		right()
		assertFocused("row-trending:lead")
		right(3)
		down()
		assertFocused("row-popular-movies:hollow-tide")
		up()
		assertFocused("row-trending:no-way-back")
		right(12)
		assertFocused("row-trending:moana-tides")
		assertTrue("trending" in rowEnds)
		// Loading more may have failed. Walking back and forth at the end tries again.
		rowEnds.clear()
		left()
		right()
		assertTrue("trending" in rowEnds)
		down(3)
		assertFocused("row-popular-shows:tv-hollow-tide")
		capture("23-seerr-discover-last-row")
		up(3)
		assertFocused("tabs:Discover")
		left(2)
		assertFocused("rail:Seerr")
	}

	@Test
	fun searchTabOpensSearchAndTheOtherTabsSwitch() {
		show(SeerrTab.Discover)
		up()
		left()
		assertFocused("tabs:search")
		select()
		assertEquals(1, searches)
		assertEquals(SeerrTab.Discover, state.selectedTab)
		right(2)
		select()
		assertEquals(SeerrTab.Movies, state.selectedTab)
		assertFocused("tabs:Movies")
		down()
		assertFocused("content:brand-new-day")
		back()
		assertFocused("rail:Seerr")
	}

	@Test
	fun moviesMatchTheDesign() {
		show(SeerrTab.Movies)
		assertFocused("content:brand-new-day")
		right(3)
		assertFocused("content:wildwater")
		capture("24-seerr-movies")
		assertEquals(0, shown.first)
		right(5)
		assertFocused("content:the-death-of-rook")
		up()
		assertFocused("toolbar:filter")
	}

	@Test
	fun moviesFoldTheHeaderAndLoadAhead() {
		show(SeerrTab.Movies)
		down(2)
		assertFocused("content:under-the-pier")
		capture("24-seerr-movies-scrolled")
		assertTrue(shown.last >= 24)
		down()
		assertFocused("content:under-the-pier")
	}

	@Test
	fun anotherOrderStartsFromTheTop() {
		show(SeerrTab.Movies)
		right(7)
		down()
		up(2)
		left()
		assertFocused("toolbar:sort")
		select()
		assertFocused("list:popularity")
		capture("24-seerr-movies-sort")
		down()
		select()
		assertEquals("release", state.listing.sort?.selected)
		assertFocused("toolbar:sort")
		down()
		assertFocused("content:brand-new-day")
	}

	@Test
	fun requestsShowWhenAndForWhatTheyWereMade() {
		show(SeerrTab.Requests)
		assertFocused("content:salt-iron")
		right()
		compose.onNodeWithText("Requested 12 Jul").assertExists()
		compose.onNodeWithText("Seasons 1–3, 5").assertExists()
		compose.onNodeWithText("12 Jul · S1–3, 5").assertExists()
		compose.onNodeWithText("3 of 10 movie requests left this week").assertExists()
		capture("seerr-requests")
		select()
		assertEquals(listOf("nightjar"), opened)
	}

	@Test
	fun requestsCanBeFiltered() {
		show(SeerrTab.Requests)
		up()
		right(4)
		assertFocused("toolbar:status")
		select()
		capture("seerr-requests-filter")
		down()
		select()
		assertEquals(RequestFilter.Pending, state.requestFilter)
		assertFocused("toolbar:status")
		down()
		assertFocused("content:the-odyssey")
		capture("seerr-requests-pending")
	}

	@Test
	fun filterWithoutRequestsLeadsBackToAll() {
		show(SeerrTab.Requests)
		state = state.copy(requestFilter = RequestFilter.Declined, listing = BrowseListing(SeerrFixtures.items(emptyList())))
		settle()
		assertFocused("content:action")
		capture("seerr-requests-none-declined")
		select()
		assertEquals(RequestFilter.All, state.requestFilter)
		assertFocused("content:salt-iron")
	}

	@Test
	fun withoutRequestsThePageLeadsToDiscover() {
		show(SeerrTab.Requests, SeerrFixtures.items(emptyList()))
		assertFocused("content:action")
		assertEquals(0, compose.onAllNodesWithText("All").fetchSemanticsNodes().size)
		capture("seerr-requests-empty")
		select()
		assertEquals(SeerrTab.Discover, state.selectedTab)
		assertFocused("row-trending:lead")
	}

	@Test
	fun loadingShowsPlaceholdersAndFocusArrivesWithTheTitles() {
		show(SeerrTab.Discover, BrowseContent.Loading)
		capture("23-seerr-discover-loading")
		up()
		assertFocused("tabs:Discover")
		right(3)
		select()
		assertFocused("tabs:Requests")
		compose.runOnUiThread { state = state.copy(listing = BrowseListing(BrowseContent.Loading)) }
		settle()
		capture("seerr-requests-loading")
	}

	@Test
	fun failuresOfferAnotherAttempt() {
		show(SeerrTab.Movies, BrowseContent.Offline)
		assertFocused("content:action")
		capture("24-seerr-movies-offline")
		select()
		val failed = BrowseContent.Failed("Seerr answered with an error (500).")
		compose.runOnUiThread { state = state.copy(listing = state.listing.copy(content = failed)) }
		settle()
		assertFocused("content:action")
		capture("24-seerr-movies-failed")
		select()
		assertEquals(2, retries)
	}

	@Test
	fun lightThemeAndRightToLeft() {
		show(SeerrTab.Requests, appearance = CrackflixAppearance(light = true), direction = LayoutDirection.Rtl)
		left(2)
		assertFocused("content:the-odyssey")
		capture("seerr-requests-light-rtl")
	}

	private companion object {
		val RequestStatusOf = mapOf(RequestFilter.Pending to RequestStatus.Requested)
	}
}
