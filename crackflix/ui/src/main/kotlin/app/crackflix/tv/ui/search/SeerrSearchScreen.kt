package app.crackflix.tv.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.BrowsePage
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus

/** Everything the search page of the Seerr section shows. */
@Immutable
data class SeerrSearchState(
	/** "Search", "Seerr" and the connection: "Online · 2 ms". */
	val title: PageTitle,
	/** The tabs of the Seerr section, the same on each of its pages. The one for search has only an icon. */
	val tabs: List<Tab>,
	/** Id of the search tab. */
	val selectedTab: String,
	val search: SearchState = SearchState(),
)

/** What the user can do on the search page of the Seerr section. */
@Immutable
class SeerrSearchActions(
	val search: SearchActions = SearchActions(),
	/** Opens another page of the section. Not called for the tab that is already open. */
	val onSelectTab: (String) -> Unit = {},
)

/** Search in everything Seerr knows, with the header of the Seerr section above it. */
@Composable
fun SeerrSearchScreen(state: SeerrSearchState, actions: SeerrSearchActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus(KeysRegion)
	val keys = rememberFocusGroup(KeysRegion, SearchKey.focusKeys, owner = focus)
	val editor = rememberQueryEditor(state.search.query, actions.search.onQueryChange)
	BrowsePage(
		title = state.title,
		modifier = modifier.typing(editor, keys),
		ambient = Ambient.Seerr,
		focus = focus,
		tabs = state.tabs,
		selectedTab = state.selectedTab,
		hasPill = false,
		onSelectTab = { if (it != state.selectedTab) actions.onSelectTab(it) },
	) {
		SearchLayout(state.search, actions.search, SeerrLook, editor, focus, keys, onLeaveUp = { focus.focus("tabs") })
	}
}

/**
 * The keys are a little lower than in the library, so the keyboard ends within the safe area in spite of the header. The results
 * start below the tabs, which reach over their column.
 */
private val SeerrLook = SearchLook(
	fieldTop = 204,
	keyHeight = 77,
	results = ResultsPlacement(top = 194, clipTop = 190, keyline = 328, topSpacing = 27),
	isLegendBelowKeys = false,
	hint = R.string.crackflix_search_seerr_hint,
	offlineTitle = R.string.crackflix_search_seerr_offline_title,
	offlineMessage = R.string.crackflix_search_seerr_offline_message,
)
