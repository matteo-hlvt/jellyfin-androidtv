package app.crackflix.tv.ui.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.model.MediaType

/** The titles of one genre, studio or collection. */
@Immutable
data class CategoryState(
	/** "Action movies". */
	val title: String,
	val type: MediaType,
	/** Holds [BrowseContent.Items]. */
	val listing: BrowseListing = BrowseListing(),
	/** Tabs of the library this page was opened from. */
	val tabs: List<LibraryTab> = emptyList(),
	/** The tab this page was opened from. */
	val parentTab: LibraryTab? = null,
)

/** What the user can do on a category page. BACK is left to the app, which returns to the library. */
@Immutable
class CategoryActions(
	/** Leaves this page for a tab of the library, also for the one it was opened from. */
	val onSelectTab: (LibraryTab) -> Unit = {},
	val list: BrowseActions = BrowseActions(),
)

/** The page behind a genre, studio or collection tile. */
@Composable
fun CategoryScreen(state: CategoryState, actions: CategoryActions, modifier: Modifier = Modifier) {
	val items = (state.listing.content as? BrowseContent.Items)?.library?.items
	ListingPage(
		title = PageTitle(state.title, items?.let { countOf(state.type, it.size) }, isNested = true),
		listing = state.listing,
		layout = ListingLayout.Posters,
		actions = actions.list,
		empty = categoryNotice(),
		modifier = modifier,
		ambient = if (state.type == MediaType.Series) Ambient.Series else Ambient.Movies,
		tabs = libraryTabs(state.tabs),
		selectedTab = state.parentTab?.name,
		onSelectTab = { id -> actions.onSelectTab(LibraryTab.valueOf(id)) },
		onEmpty = actions.list.onRetry,
	)
}
