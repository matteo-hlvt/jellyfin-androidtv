package app.crackflix.tv.ui.search

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchScreenTest : ScreenTest() {
	private var state by mutableStateOf(SearchFixtures.library)
	private val events = mutableListOf<String>()
	private val actions = SearchActions(
		onQueryChange = { state = state.copy(query = it) },
		onVoice = { events += "voice" },
		onClearRecent = { state = state.copy(recent = emptyList()) },
		onSelect = { row, card -> events += "${row.id}:${card.id}" },
		onTopAction = { top, action -> events += "$action:${top.card.id}" },
		onNotice = { events += "notice" },
		onRowNotice = { events += "notice:${it.id}" },
	)

	private fun show(
		initial: SearchState = state,
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
	) {
		state = initial
		showInShell(RailDestination.Search, appearance = appearance, direction = direction) { SearchScreen(state, actions) }
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("content:A")
		down(3)
		right()
		assertFocused("content:T")
		capture("04-search")
	}

	@Test
	fun typesDeletesAndEditsInTheMiddle() {
		show(SearchState())
		select()
		right()
		select()
		assertEquals("ab", state.query)
		repeat(6) { down() }
		assertFocused("content:right")
		left()
		select()
		up(6)
		right(2)
		select()
		assertEquals("acb", state.query)
		capture("04-search-caret")
		press(Key.Backspace)
		assertEquals("ab", state.query)
		press(Key.Backspace)
		assertEquals("b", state.query)
		press(Key.Backspace)
		assertEquals("b", state.query)
		press(Key.Delete)
		assertEquals("", state.query)
		assertFocused("content:C")
		back()
		assertFocused("rail:Search")
		right()
		assertFocused("content:C")
	}

	@Test
	fun backLeavesTheKeyboardWithoutErasingTheSearch() {
		show(SearchState(query = "salt"))
		back()
		assertFocused("rail:Search")
		assertEquals("salt", state.query)
	}

	@Test
	fun spaceBarCoversTwoColumns() {
		show()
		down(5)
		right(3)
		assertFocused("content:7")
		down()
		assertFocused("content:space")
		select()
		assertEquals("sal ", state.query)
		right()
		assertFocused("content:delete")
		select()
		assertEquals("sal", state.query)
		left()
		assertFocused("content:space")
		down()
		assertFocused("content:space")
		right(2)
		assertFocused("content:clear")
		select()
		assertEquals("", state.query)
	}

	@OptIn(ExperimentalTestApi::class)
	@Test
	fun heldDeleteRepeats() {
		show(SearchFixtures.library.copy(query = "salt and iron"))
		down(6)
		right(3)
		assertFocused("content:delete")
		compose.onRoot().performKeyInput {
			keyDown(Key.DirectionCenter)
			advanceEventTime(900)
			keyUp(Key.DirectionCenter)
		}
		settle()
		assertTrue("'${state.query}' lost several characters", state.query.length in 1..8)
		assertTrue("salt and iron".startsWith(state.query))
	}

	@OptIn(ExperimentalTestApi::class)
	@Test
	fun hardwareKeyboardTypesWhereverFocusIs() {
		show()
		right(6)
		assertFocused("top-result:play")
		listOf(Key.T, Key.Spacebar, Key.Nine).forEach { press(it) }
		assertEquals("salt 9", state.query)
		press(Key.MoveHome)
		press(Key.Delete)
		press(Key.MoveEnd)
		press(Key.Backspace)
		assertEquals("alt ", state.query)
		assertFocused("top-result:play")
		assertEquals(emptyList<String>(), events)
	}

	@Test
	fun resultsAreReachedFromTheLastColumnAndLeadBackToTheKey() {
		show()
		down()
		right(6)
		assertFocused("top-result:play")
		up()
		assertFocused("top-result:play")
		select()
		right()
		select()
		down()
		assertFocused("row-matches:salt-flats")
		right(4)
		assertFocused("row-matches:saltburn-lane")
		capture("04-search-results")
		select()
		down()
		assertFocused("row-discover:salt-of-the-earth")
		down()
		assertFocused("row-discover:salt-of-the-earth")
		up()
		assertFocused("row-matches:saltburn-lane")
		assertTrue(back())
		assertFocused("content:L")
		right()
		assertFocused("top-result:details")
		left(2)
		assertFocused("content:L")
		assertEquals(listOf("play:salt-iron", "details:salt-iron", "matches:saltburn-lane"), events)
		capture("04-search-back-at-keys")
	}

	@Test
	fun recentSearchesAndVoiceSitAboveTheKeyboard() {
		show()
		right(2)
		up()
		assertFocused("recent:copper sky")
		select()
		assertEquals("copper sky", state.query)
		capture("04-search-recent")
		up()
		assertFocused("voice:pill")
		select()
		assertEquals(listOf("voice"), events)
		up()
		assertFocused("voice:pill")
		down()
		assertFocused("recent:1999")
		right()
		assertFocused("clear-recent:button")
		capture("04-search-clear-recent")
		select()
		assertEquals(emptyList<String>(), state.recent)
		assertFocused("content:C")
		up()
		assertFocused("voice:pill")
		left()
		assertFocused("rail:Search")
	}

	@Test
	fun listeningIsShownAndBackStopsIt() {
		show(SearchState(voice = VoiceSearch.Listening))
		capture("04-search-listening")
		assertTrue(back())
		assertEquals(listOf("voice"), events)
		assertFocused("content:A")
		state = state.copy(voice = VoiceSearch.Ready, query = "salt")
		settle()
		press(Key.S)
		assertEquals("salts", state.query)
	}

	@Test
	fun manyRecentSearchesScroll() {
		show(SearchState(recent = listOf("nightjar", "the long way down from the lighthouse at the end", "copper sky", "1999", "salt", "iron")))
		up()
		right(4)
		assertFocused("recent:salt")
		capture("04-search-recent-many")
		right(2)
		assertFocused("clear-recent:button")
	}

	@Test
	fun loadingKeepsFocusAndTheOldResults() {
		show(SearchState(query = "s", isSearching = true))
		right(6)
		assertFocused("content:F")
		capture("04-search-loading")
		state = SearchFixtures.library.copy(isSearching = true)
		settle()
		assertFocused("content:F")
		compose.onNodeWithText("Matches").assertExists()
		compose.onNodeWithText("SEARCHING").assertExists()
	}

	@Test
	fun emptyFieldOffersSuggestionsOrAHint() {
		show(SearchState())
		right(6)
		assertFocused("content:F")
		capture("04-search-empty")
		state = state.copy(suggestions = SearchFixtures.suggestions)
		settle()
		right()
		assertFocused("row-recent-movies:ashgrove")
		capture("04-search-suggestions")
	}

	@Test
	fun nothingFoundNamesTheQuery() {
		show(SearchState(query = "salzx", content = SearchContent.Results("salzx")))
		compose.onNodeWithText("No results for “salzx”").assertExists()
		capture("04-search-no-results")
	}

	@Test
	fun offlineCanBeRetried() {
		show(SearchState(query = "salt", content = SearchContent.Offline))
		right(6)
		assertFocused("results:action")
		capture("04-search-offline")
		select()
		assertEquals(listOf("notice"), events)
		state = SearchFixtures.library
		settle()
		assertFocused("top-result:play")
	}

	@Test
	fun oneSourceMayFailOnItsOwn() {
		val notice = Notice(NoticeKind.Error, "TMDB did not answer", "Results from your library are not affected.", "Try again")
		show(
			SearchFixtures.library.copy(
				content = SearchContent.Results(
					"sal",
					top = null,
					rows = listOf(SearchFixtures.matches, SearchFixtures.discover.copy(cards = emptyList())),
					notices = mapOf("discover" to notice),
				),
			),
		)
		right(6)
		assertFocused("row-matches:salt-flats")
		down()
		assertFocused("row-discover:action")
		capture("04-search-row-failed")
		select()
		assertEquals(listOf("notice:discover"), events)
	}

	@Test
	fun newResultsStartFromTheBeginning() {
		show()
		right(6)
		down()
		right(5)
		left(6)
		assertFocused("content:F")
		state = state.copy(content = SearchContent.Results("salt", null, listOf(SearchFixtures.matches)))
		settle()
		right()
		assertFocused("row-matches:salt-flats")
	}

	@Test
	fun comingBackFromATitleRestoresTheCardAndTheText() {
		var isOpen by mutableStateOf(true)
		showInShell(RailDestination.Search) {
			val pages = rememberSaveableStateHolder()
			if (isOpen) pages.SaveableStateProvider("search") { SearchScreen(state, actions) }
		}
		select()
		assertEquals("sala", state.query)
		right(6)
		down()
		right(5)
		assertFocused("row-matches:assault-on-saltmarsh")
		isOpen = false
		settle()
		isOpen = true
		settle()
		assertFocused("row-matches:assault-on-saltmarsh")
		capture("04-search-restored")
		back()
		assertFocused("content:F")
		back()
		assertFocused("rail:Search")
		assertEquals("sala", state.query)
	}

	@Test
	fun longAndMissingDetailsFit() {
		show(SearchState("the extraordinary and mostly forgotten voyages", content = SearchContent.Results("the", SearchFixtures.longTitle)))
		capture("04-search-long")
	}

	@Test
	fun rightToLeftInLightTheme() {
		show(appearance = CrackflixAppearance(light = true), direction = LayoutDirection.Rtl)
		assertFocused("content:A")
		left()
		assertFocused("top-result:play")
		capture("04-search-rtl-light")
		right()
		assertFocused("content:A")
	}

	@Test
	fun withoutVoiceAndRecentSearchesTheKeyboardEndsAtTheTop() {
		show(SearchFixtures.library.copy(recent = emptyList(), voice = VoiceSearch.Unavailable))
		up()
		assertFocused("content:A")
		left()
		assertFocused("rail:Search")
		assertFalse(events.isNotEmpty())
	}
}
