package app.crackflix.tv.ui.browse

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.theme.CrackflixPalette

/** The tabs of a library page. Movies offer collections, TV shows offer studios. */
enum class LibraryTab(@param:StringRes internal val label: Int, internal val layout: ListingLayout) {
	/** Rows with what to watch next. */
	Recommended(R.string.crackflix_browse_tab_recommended, ListingLayout.Rows),

	/** Every title. */
	Library(R.string.crackflix_browse_tab_library, ListingLayout.Posters),
	Genres(R.string.crackflix_browse_tab_genres, ListingLayout.Genres),
	Collections(R.string.crackflix_browse_tab_collections, ListingLayout.Collections),
	Studios(R.string.crackflix_browse_tab_studios, ListingLayout.Studios),
}

/** Everything a library page shows. */
@Immutable
data class LibraryState(
	/** Name of the library. */
	val title: String,
	/** What the library holds. It decides the colour of the page and what its items are called. */
	val type: MediaType,
	/** Tabs this library offers, in order. */
	val tabs: List<LibraryTab>,
	val selectedTab: LibraryTab,
	/** Content of [selectedTab]. When the user switches tabs, change both at once. */
	val listing: BrowseListing = BrowseListing(),
	/** Titles in the whole library, once known. */
	val itemCount: Int? = null,
)

/** What the user can do on a library page. */
@Immutable
class LibraryActions(
	val onSelectTab: (LibraryTab) -> Unit = {},
	/** What happens in the list of the selected tab. */
	val list: BrowseActions = BrowseActions(),
)

/** A library of movies or TV shows with its tabs. */
@Composable
fun LibraryScreen(state: LibraryState, actions: LibraryActions, modifier: Modifier = Modifier) {
	val offersLibrary = state.selectedTab == LibraryTab.Recommended && LibraryTab.Library in state.tabs
	ListingPage(
		title = PageTitle(state.title, libraryDetail(state)),
		listing = state.listing,
		layout = state.selectedTab.layout,
		actions = actions.list,
		empty = libraryNotice(state.selectedTab, state.type, offersLibrary),
		modifier = modifier,
		ambient = when {
			state.selectedTab == LibraryTab.Genres -> Ambient.Genres
			state.selectedTab == LibraryTab.Studios -> StudiosAmbient
			state.type == MediaType.Series -> Ambient.Series
			else -> Ambient.Movies
		},
		tabs = libraryTabs(state.tabs),
		selectedTab = state.selectedTab.name,
		onSelectTab = { id -> actions.onSelectTab(LibraryTab.valueOf(id)) },
		onEmpty = { if (offersLibrary) actions.onSelectTab(LibraryTab.Library) else actions.list.onRetry() },
	)
}

private val StudiosAmbient = Ambient(CrackflixPalette.Violet, .11f, x = 770, radius = 506)

@Composable
internal fun libraryTabs(tabs: List<LibraryTab>): List<Tab> = tabs.map { Tab(it.name, stringResource(it.label)) }

/** "383 items", or what the tab groups them by: "29 genres · 383 items". */
@Composable
private fun libraryDetail(state: LibraryState): String? {
	val content = state.listing.content
	val total = state.itemCount?.let { countOf(state.type, it) }
	return when (content) {
		is BrowseContent.Items -> countOf(state.type, content.library.items.size)
		is BrowseContent.Tiles -> when (state.selectedTab) {
			LibraryTab.Studios -> countOf(R.plurals.crackflix_browse_studios, content.tiles.size)
			LibraryTab.Collections -> countOf(R.plurals.crackflix_browse_collections, content.tiles.size)
			else -> listOfNotNull(countOf(R.plurals.crackflix_browse_genres, content.tiles.size), total)
				.joinToString(" · ")
				.ifEmpty { null }
		}
		else -> total
	}
}
