package app.crackflix.tv.ui.search

import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.AmbientLight
import app.crackflix.tv.ui.component.BottomFade
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.shell.HideClock

/**
 * Search in the library, with room for rows from other sources. The page is typed on: focus starts on the keyboard and results
 * appear beside it without taking it away.
 */
@Composable
fun SearchScreen(state: SearchState, actions: SearchActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus(KeysRegion)
	val keys = rememberFocusGroup(KeysRegion, SearchKey.focusKeys, owner = focus)
	val editor = rememberQueryEditor(state.query, actions.onQueryChange)
	val scroll = rememberLazyListState()
	val isScrolled by remember(scroll) {
		derivedStateOf { scroll.firstVisibleItemIndex > 0 || scroll.firstVisibleItemScrollOffset > 0 }
	}
	HideClock(isScrolled)

	FocusScreen(focus, modifier.typing(editor, keys)) {
		AmbientLight(Ambient.Search)
		SearchLayout(state, actions, LibraryLook, editor, focus, keys, scroll)
		BottomFade(start = ResultsClip)
	}
}

private val LibraryLook = SearchLook(
	fieldTop = 96,
	keyHeight = 82,
	results = ResultsPlacement(top = 52, clipTop = 0, keyline = 220, topSpacing = 18),
	isLegendBelowKeys = true,
	hint = R.string.crackflix_search_hint,
	offlineTitle = R.string.crackflix_browse_offline_title,
	offlineMessage = R.string.crackflix_browse_offline_message,
)
