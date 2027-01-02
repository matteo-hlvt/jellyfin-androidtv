package app.crackflix.tv.ui.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.ThumbShape
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class LibraryScreenTest : ScreenTest() {
	private var state by mutableStateOf(BrowseFixtures.recommendedMovies)
	private val events = mutableListOf<String>()

	private val actions = LibraryActions(
		onSelectTab = { tab ->
			events += "tab $tab"
			state = when (tab) {
				LibraryTab.Recommended -> BrowseFixtures.recommendedMovies
				LibraryTab.Library -> BrowseFixtures.movieLibrary
				LibraryTab.Genres -> BrowseFixtures.genres
				else -> BrowseFixtures.movies(tab, BrowseListing())
			}
		},
		list = BrowseActions(
			onOpen = { events += "open ${it.id}" },
			onLongPress = { events += "menu ${it.id}" },
			onOpenTile = { events += "tile ${it.id}" },
			onShow = { events += "show $it" },
			onRowEnd = { events += "end ${it.id}" },
			onRetry = { events += "retry" },
		),
	)

	private fun show(state: LibraryState, destination: RailDestination = RailDestination.Movies, postersPerRow: Int = 8) {
		this.state = state
		showInShell(destination, appearance = CrackflixAppearance(postersPerRow = postersPerRow)) { LibraryScreen(this.state, actions) }
	}

	@Test
	fun theStripKeepsThePictureOfTheCard() {
		val wide = Reflection("a", "Airglow", art = Art("wide.jpg"), artShape = ThumbShape.Landscape)
		val card = MediaCard("a", "Airglow", reflection = wide)
		val details = wide.copy(overview = "More", art = Art("poster.jpg"), artShape = ThumbShape.Poster)
		assertEquals(wide.copy(overview = "More"), BrowseListing(details = details).reflectionOf(card))
	}

	@Test
	fun recommendedMovies() {
		show(BrowseFixtures.recommendedMovies)
		assertFocused("row-next:copper-sky-next")
		capture("05-movies-recommended")
		up()
		assertFocused("tabs:Recommended")
		down()
		assertFocused("row-next:copper-sky-next")
		down(2)
		assertFocused("row-because:hollow-tide")
		capture("05-movies-recommended-end")
		down()
		assertFocused("row-because:hollow-tide")
		select()
		assertEquals("open hollow-tide", events.last())
	}

	@Test
	fun recommendedShows() {
		show(BrowseFixtures.recommendedShows, RailDestination.Shows)
		assertFocused("row-next:nightjar")
		capture("10-tv-shows-recommended")
		right(2)
		down()
		up()
		assertFocused("row-next:copper-sky")
		assertEquals("end next", events.last())
	}

	@Test
	fun showLibrary() {
		show(BrowseFixtures.showLibrary, RailDestination.Shows)
		assertFocused("content:nightjar-series")
		capture("11-tv-shows-library")
	}

	@Test
	fun genres() {
		show(BrowseFixtures.genres)
		assertFocused("content:action")
		capture("08-movies-genres")
		right(5)
		assertFocused("content:drama")
		up()
		assertFocused("toolbar:sort")
		down()
		assertFocused("content:drama")
		down(5)
		assertFocused("content:more-13")
		capture("08-movies-genres-end")
		select()
		assertEquals("tile more-13", events.last())
	}

	@Test
	fun studios() {
		show(BrowseFixtures.studios, RailDestination.Shows)
		assertFocused("content:northlight")
		capture("12-tv-shows-studios")
	}

	@Test
	fun switchingTabsKeepsFocusOnTheTabAndRemembersThePlaceInEach() {
		show(BrowseFixtures.movieLibrary)
		right(2)
		assertFocused("content:amberdown")
		up()
		right()
		assertFocused("tabs:Genres")
		select()
		assertFocused("tabs:Genres")
		down()
		right()
		assertFocused("content:animation")
		up()
		assertFocused("tabs:Genres")
		left()
		select()
		assertFocused("tabs:Library")
		capture("06-movies-library-returned")
		down()
		assertFocused("content:amberdown")
	}

	@Test
	fun loadingKeepsTheShapeOfThePage() {
		show(BrowseFixtures.movies(LibraryTab.Recommended, BrowseListing()))
		capture("browse-loading-recommended")
		up()
		assertFocused("tabs:Recommended")
		right(3)
		select()
		assertFocused("tabs:Collections")
		capture("browse-loading-collections")
		compose.runOnUiThread {
			state = BrowseFixtures.movies(LibraryTab.Collections, BrowseListing(BrowseContent.Tiles(BrowseFixtures.genreTiles.take(1))))
		}
		settle()
		assertFocused("tabs:Collections")
		down()
		assertFocused("content:action")
		capture("browse-one-collection")
	}

	@Test
	fun contentThatArrivesLateTakesFocus() {
		show(BrowseFixtures.movies(LibraryTab.Library, BrowseListing()))
		capture("browse-loading-library")
		assertEquals(emptyList<String>(), events)
		compose.runOnUiThread { state = BrowseFixtures.movieLibrary }
		settle()
		assertFocused("content:airglow")
		assertEquals(listOf("show 0..23"), events)

		compose.runOnUiThread { state = BrowseFixtures.movies(LibraryTab.Recommended, BrowseListing()) }
		settle()
		compose.runOnUiThread { state = BrowseFixtures.recommendedMovies }
		settle()
		assertFocused("row-next:copper-sky-next")
	}

	@Test
	fun selectDoesNothingWhileThereIsNothingToSelect() {
		show(BrowseFixtures.movies(LibraryTab.Library, BrowseListing()))
		select()
		assertFocused("screen:page")
		compose.runOnUiThread { state = BrowseFixtures.movieLibrary }
		settle()
		assertFocused("content:airglow")
	}

	@Test
	fun noticesHaveSomethingToFocus() {
		show(BrowseFixtures.movies(LibraryTab.Recommended, BrowseListing(BrowseContent.Rows(emptyList()))))
		assertFocused("content:action")
		capture("browse-empty-recommended")
		select()
		assertEquals("tab Library", events.first())
		assertFocused("content:airglow")

		compose.runOnUiThread { state = BrowseFixtures.movies(LibraryTab.Library, BrowseListing(BrowseContent.Offline)) }
		settle()
		assertFocused("content:action")
		capture("browse-offline")
		up()
		assertFocused("tabs:Library")
		down()
		select()
		assertEquals("retry", events.last())

		compose.runOnUiThread { state = BrowseFixtures.movies(LibraryTab.Genres, BrowseListing(BrowseContent.Failed())) }
		settle()
		assertFocused("content:action")
		capture("browse-failed")
	}

	@Test
	fun listThatIsSortedLaterStaysAtTheTop() {
		val listing = BrowseFixtures.movieLibrary.listing
		show(BrowseFixtures.movieLibrary)
		up()
		compose.runOnUiThread { state = state.copy(listing = listing.copy(sort = BrowseFixtures.sort.copy(isDescending = true))) }
		settle()
		compose.runOnUiThread {
			state = state.copy(listing = state.listing.copy(content = BrowseFixtures.items(Fixtures.longLibrary(383).reversed())))
		}
		settle()
		assertFocused("tabs:Library")
		capture("browse-sorted-later")
		down()
		assertFocused("content:ballast-382")
	}

	@Test
	fun largerPostersAndTheContextMenu() {
		show(BrowseFixtures.movieLibrary, postersPerRow = 6)
		right(5)
		capture("browse-six-per-row")
		right()
		assertFocused("letters:A")
		left()
		compose.onRoot().performKeyInput { keyDown(Key.DirectionCenter) }
		settle()
		compose.onRoot().performKeyInput { keyUp(Key.DirectionCenter) }
		settle()
		assertEquals("menu the-atlas-room", events.last())
	}

	@Test
	fun incompleteAndLongItemsKeepTheirShape() {
		val bare = Fixtures.library[0].copy(meta = null, reflection = null, watched = false)
		val long = Fixtures.card("The Extraordinarily Long Voyage of the Quiet Fleet Beyond the Edge of the Winter Sea", "2023", 40)
			.let { it.copy(reflection = it.reflection?.copy(facts = List(6) { "Another long fact" }, overview = "Words ".repeat(80))) }
		show(BrowseFixtures.movies(LibraryTab.Library, BrowseListing(BrowseContent.Items(LibraryItems(listOf(long, bare))))))
		capture("browse-long-title")
		right()
		assertFocused("content:airglow")
		capture("browse-bare-item")
		up()
		assertFocused("tabs:Library")
	}
}
