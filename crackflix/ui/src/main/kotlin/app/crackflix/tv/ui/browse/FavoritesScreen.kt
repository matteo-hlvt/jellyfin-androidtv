package app.crackflix.tv.ui.browse

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab

/** The tabs of Favorites. */
enum class FavoritesTab(
	@param:StringRes internal val label: Int,
	@param:PluralsRes internal val count: Int,
	internal val layout: ListingLayout,
) {
	Movies(R.string.crackflix_browse_tab_movies, R.plurals.crackflix_browse_movies, ListingLayout.Posters),
	Shows(R.string.crackflix_browse_tab_shows, R.plurals.crackflix_browse_series, ListingLayout.Posters),
	Episodes(R.string.crackflix_browse_tab_episodes, R.plurals.crackflix_browse_episodes, ListingLayout.Episodes),
	People(R.string.crackflix_browse_tab_people, R.plurals.crackflix_browse_people, ListingLayout.People),
}

/** Everything Favorites shows. */
@Immutable
data class FavoritesState(
	val selectedTab: FavoritesTab = FavoritesTab.Movies,
	/** Content of [selectedTab]. When the user switches tabs, change both at once. */
	val listing: BrowseListing = BrowseListing(),
	val tabs: List<FavoritesTab> = FavoritesTab.entries,
)

/** What the user can do in Favorites. */
@Immutable
class FavoritesActions(
	val onSelectTab: (FavoritesTab) -> Unit = {},
	/** Opens the library where favorites for an empty tab can be found: TV shows for shows and episodes, movies for the others. */
	val onBrowse: (FavoritesTab) -> Unit = {},
	val list: BrowseActions = BrowseActions(),
)

/** Everything the profile marked with a heart. */
@Composable
fun FavoritesScreen(state: FavoritesState, actions: FavoritesActions, modifier: Modifier = Modifier) {
	val tab = state.selectedTab
	val items = (state.listing.content as? BrowseContent.Items)?.library?.items
	ListingPage(
		title = PageTitle(stringResource(R.string.crackflix_nav_favorites), items?.let { countOf(tab.count, it.size) }),
		listing = state.listing,
		layout = tab.layout,
		actions = actions.list,
		empty = favoritesNotice(tab),
		modifier = modifier,
		ambient = Ambient.Favorites,
		tabs = state.tabs.map { Tab(it.name, stringResource(it.label)) },
		selectedTab = tab.name,
		onSelectTab = { id -> actions.onSelectTab(FavoritesTab.valueOf(id)) },
		onEmpty = { actions.onBrowse(tab) },
	)
}
