package app.crackflix.tv.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoritesScreenTest : ScreenTest() {
	private var state by mutableStateOf(BrowseFixtures.favoriteMovies)
	private val browsed = mutableListOf<FavoritesTab>()

	private fun show(state: FavoritesState, appearance: CrackflixAppearance = CrackflixAppearance()) {
		this.state = state
		showInShell(RailDestination.Favorites, appearance = appearance) {
			FavoritesScreen(
				this.state,
				FavoritesActions(
					onSelectTab = { tab ->
						this.state = when (tab) {
							FavoritesTab.Movies -> BrowseFixtures.favoriteMovies
							FavoritesTab.Shows -> BrowseFixtures.favoriteShows
							FavoritesTab.Episodes -> BrowseFixtures.favoriteEpisodes
							FavoritesTab.People -> BrowseFixtures.favoritePeople
						}
					},
					onBrowse = { browsed += it },
				),
			)
		}
	}

	@Test
	fun movies() {
		show(BrowseFixtures.favoriteMovies)
		assertFocused("content:copper-sky")
		capture("13-favorites-movies")
	}

	@Test
	fun shows() {
		show(BrowseFixtures.favoriteShows)
		assertFocused("content:nightjar-series")
		capture("14-favorites-tv-shows")
	}

	@Test
	fun episodes() {
		show(BrowseFixtures.favoriteEpisodes)
		assertFocused("content:the-long-dusk")
		capture("15-favorites-episodes")
		right(3)
		down()
		assertFocused("content:vesper-station")
	}

	@Test
	fun people() {
		show(BrowseFixtures.favoritePeople)
		assertFocused("content:ilse-marren")
		capture("16-favorites-people")
		down()
		assertFocused("content:javon-ellery")
	}

	@Test
	fun lightTheme() {
		show(BrowseFixtures.favoriteMovies, CrackflixAppearance(light = true))
		capture("13-favorites-movies-light")
	}

	@Test
	fun eachTabRemembersItsOwnPlace() {
		show(BrowseFixtures.favoriteMovies)
		right(2)
		up()
		right()
		select()
		down()
		assertFocused("content:nightjar-series")
		up()
		select()
		assertFocused("tabs:Shows")
		left()
		select()
		down()
		assertFocused("content:the-people-that-wait")
	}

	@Test
	fun removingAFavoriteMovesFocusToTheNearestAndThenToTheNotice() {
		show(BrowseFixtures.favoriteMovies)
		right(2)
		remove("the-people-that-wait")
		assertFocused("content:stowaway-season")
		compose.runOnUiThread { state = state.copy(listing = state.listing.copy(content = BrowseFixtures.items(emptyList()))) }
		settle()
		assertFocused("content:action")
		capture("browse-empty-favorites")
		select()
		assertEquals(listOf(FavoritesTab.Movies), browsed)
	}

	private fun remove(id: String) {
		val items = (state.listing.content as BrowseContent.Items).library.items.filterNotNull()
		compose.runOnUiThread {
			state = state.copy(listing = state.listing.copy(content = BrowseFixtures.items(items.filter { it.id != id })))
		}
		settle()
	}
}
