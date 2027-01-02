package app.crackflix.tv.ui.browse

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.component.TileCard
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Reflection

/** What fills a browse page below its header. An empty list shows the notice that belongs to the page. */
@Immutable
sealed interface BrowseContent {
	/** Nothing is known yet. The page shows placeholders in its own shape. */
	data object Loading : BrowseContent

	data class Rows(val rows: List<MediaRow>) : BrowseContent

	data class Items(val library: LibraryItems) : BrowseContent

	/** Genres, studios or collections. */
	data class Tiles(val tiles: List<TileCard>) : BrowseContent

	/** The server cannot be reached. */
	data object Offline : BrowseContent

	/** Loading failed. [message] says why when that helps the user; without it a general text is shown. */
	data class Failed(val message: String? = null) : BrowseContent
}

/** The content of one page or tab, with the controls that belong to it. */
@Immutable
data class BrowseListing(
	val content: BrowseContent = BrowseContent.Loading,
	/** Null leaves the control out of the toolbar. */
	val sort: SortControl? = null,
	/** Null leaves the control out of the toolbar. */
	val filter: FilterControl? = null,
	/** Choices about how the list looks, such as posters per row. Empty leaves the control out of the toolbar. */
	val view: List<ChoiceGroup> = emptyList(),
	/** What is listed and in which order: "Genre: Action · sorted by name (A–Z)". Shown along the bottom edge. */
	val legend: String? = null,
	/** Complete details of the focused card, once they have loaded. Until then the pill shows the card's own reflection. */
	val details: Reflection? = null,
)

/** What the user can do on a browse page. */
@Immutable
class BrowseActions(
	/** Focus moved to a card. Use it to load the details the pill shows. */
	val onFocus: (MediaCard) -> Unit = {},
	/** These cells of a grid are on screen. Load them and what surrounds them. Called again whenever the list changes. */
	val onShow: (IntRange) -> Unit = {},
	/** Focus is close to the end of a row. Called again whenever the row has grown. */
	val onRowEnd: (MediaRow) -> Unit = {},
	/** Select on a card. Cards marked as playable show a play mark, so start those right away. */
	val onOpen: (MediaCard) -> Unit = {},
	/** Long press on a card opens its context menu. Null when there is none. */
	val onLongPress: ((MediaCard) -> Unit)? = null,
	val onOpenTile: (TileCard) -> Unit = {},
	/** The user picked another order. Reload with it and put it in the next state. */
	val onSort: (SortControl) -> Unit = {},
	/** The user changed a filter or cleared them all. Reload with it and put it in the next state. */
	val onFilter: (FilterControl) -> Unit = {},
	/** The user picked the choice [choiceId] in the group [groupId] of [BrowseListing.view]. */
	val onView: (groupId: String, choiceId: String) -> Unit = { _, _ -> },
	/** Loads the page again after a failure, or to look for new content on an empty page. */
	val onRetry: () -> Unit = {},
)
