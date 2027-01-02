package app.crackflix.tv.ui.browse

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalLayoutDirection
import app.crackflix.tv.ui.component.BrowseScope
import app.crackflix.tv.ui.component.CardMetrics
import app.crackflix.tv.ui.component.GridPlacement
import app.crackflix.tv.ui.component.IndexLetter
import app.crackflix.tv.ui.component.LetterIndex
import app.crackflix.tv.ui.component.MediaGrid
import app.crackflix.tv.ui.component.rememberGridGroup
import app.crackflix.tv.ui.component.rememberLetterGroup
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.logical
import app.crackflix.tv.ui.model.MediaCard

/** A paged list of items, with the letters of the quick jump when it is sorted by name. */
@Immutable
data class LibraryItems(
	/** One entry per item in the library. Null while its page has not loaded. */
	val items: List<MediaCard?> = emptyList(),
	/** Empty when the list is not sorted by name. */
	val letters: List<IndexLetter> = emptyList(),
	/** Index of the first item of each letter. */
	val letterStarts: Map<String, Int> = emptyMap(),
)

/** What the user can do in a library grid. */
@Immutable
class GridActions(
	val onFocus: (index: Int, card: MediaCard) -> Unit = { _, _ -> },
	/** These cells are on screen. Load them and what surrounds them. Called again when the list changes. */
	val onShow: (IntRange) -> Unit = {},
	val onOpen: (MediaCard) -> Unit = {},
	val onLongPress: ((MediaCard) -> Unit)? = null,
)

/**
 * Reports the cells on screen to [onShow], also when [list] is replaced while the same cells stay visible, or when they are reported
 * again: they may still have to be loaded.
 */
@Composable
internal fun rememberShownCells(list: Any?, onShow: (IntRange) -> Unit): (IntRange) -> Unit {
	val shown = remember { mutableStateOf<IntRange?>(null) }
	val currentOnShow by rememberUpdatedState(onShow)
	LaunchedEffect(list) { snapshotFlow { shown.value }.collect { range -> if (range != null) currentOnShow(range) } }
	return { range -> if (range == shown.value) currentOnShow(range) else shown.value = range }
}

/** The grid of a library page with its quick jump index. */
@Composable
fun BoxScope.LibraryGrid(
	library: LibraryItems,
	placement: GridPlacement,
	metrics: CardMetrics,
	scope: BrowseScope,
	actions: GridActions,
) {
	val group = rememberGridGroup(library.items)
	val gridState = rememberLazyGridState()
	val hasLetters = library.letters.isNotEmpty()
	val direction = LocalLayoutDirection.current

	// Until something has had focus, a list that is sorted again must not scroll along with the item that used to be first.
	if (group.currentIndex < 0) SideEffect { gridState.requestScrollToItem(0) }

	val currentItems by rememberUpdatedState(library.items)
	val currentOnFocus by rememberUpdatedState(actions.onFocus)
	LaunchedEffect(group) {
		snapshotFlow { group.focusedKey to group.keys }.collect { (key, _) ->
			val index = group.currentIndex
			if (key != null) currentItems.getOrNull(index)?.let { currentOnFocus(index, it) }
		}
	}

	MediaGrid(
		items = library.items,
		group = group,
		placement = placement,
		metrics = metrics,
		state = gridState,
		header = scope.header,
		onExit = { move ->
			when (move.logical(direction)) {
				Move.Right -> hasLetters && scope.focus.focus("letters")
				else -> scope.leave(move)
			}
		},
		onShow = rememberShownCells(library.items, actions.onShow),
		onLongPress = actions.onLongPress,
		onPress = actions.onOpen,
	)

	if (hasLetters) {
		val current = library.letterStarts.entries
			.filter { it.value <= group.currentIndex.coerceAtLeast(0) }
			.maxByOrNull { it.value }
			?.key
		LetterIndex(
			letters = library.letters,
			current = current,
			group = rememberLetterGroup(library.letters, current),
			header = scope.header,
			onExit = { move -> move.logical(direction) == Move.Left && scope.focus.focus("content") },
			onSelect = { letter -> library.letterStarts[letter]?.let(group::focusAt) },
		)
	}
}
