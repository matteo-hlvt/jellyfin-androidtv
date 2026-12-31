package app.crackflix.tv.ui.browse

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.BrowsePage
import app.crackflix.tv.ui.component.BrowseScope
import app.crackflix.tv.ui.component.CardMetrics
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.GridPlacement
import app.crackflix.tv.ui.component.Legend
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.component.RowPlacement
import app.crackflix.tv.ui.component.RowStack
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.component.TileStyle
import app.crackflix.tv.ui.component.rememberRowStackGroup
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px

/** How a browse page arranges what it lists. */
internal enum class ListingLayout(
	/** Shape of the tiles on pages that list groups instead of titles. */
	val tile: TileStyle? = null,
	/** Whether the bottom line says which entry has focus. */
	val hasPosition: Boolean = true,
) {
	/** Rows of cards, the first of which continues what was started. */
	Rows(hasPosition = false),
	Posters,
	Episodes,
	People,
	Genres(TileStyle.Genre, hasPosition = false),
	Collections(TileStyle.Genre),
	Studios(TileStyle.Studio),
	;

	fun placement(postersPerRow: Int): GridPlacement = when (this) {
		Rows, Posters -> GridPlacement.posters(postersPerRow)
		Episodes -> GridPlacement.Episodes
		People -> GridPlacement.People
		Genres, Collections -> GridPlacement.Genres
		Studios -> GridPlacement.Studios
	}

	fun metrics(postersPerRow: Int): CardMetrics = when (this) {
		Episodes -> Cards.Episode
		People -> Cards.Person
		else -> Cards.posters(postersPerRow)
	}
}

/**
 * A page that lists titles, people or groups of titles below the shared header. Library, category and favorites pages are this page
 * with their own title, tabs and shape of content.
 *
 * @param empty takes the place of a list without entries, unless filters are the reason.
 * @param onEmpty the action of [empty].
 */
@Composable
internal fun ListingPage(
	title: PageTitle,
	listing: BrowseListing,
	layout: ListingLayout,
	actions: BrowseActions,
	empty: Notice,
	modifier: Modifier = Modifier,
	ambient: Ambient = Ambient.Movies,
	tabs: List<Tab> = emptyList(),
	selectedTab: String? = null,
	onSelectTab: (String) -> Unit = {},
	onEmpty: () -> Unit,
) {
	val content = listing.content
	val order = listing.orderKey
	val columns = CrackflixTheme.appearance.postersPerRow
	val notice = noticeFor(content, isFiltered = (listing.filter?.activeCount ?: 0) > 0, empty = empty)

	// The entry the pill and the bottom line describe, remembered for every tab and order.
	var focusedKeys by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
	val place = "$selectedTab/$order"
	// Read in lambdas only, so a focus move does not compose the whole page again.
	val entry by remember(content, place) { derivedStateOf { content.entry(focusedKeys[place]) } }
	var openSheet by rememberSaveable { mutableStateOf<String?>(null) }

	BrowsePage(
		title = title,
		modifier = modifier,
		ambient = ambient,
		ambientArt = { entry?.card?.art },
		tabs = tabs,
		selectedTab = selectedTab,
		toolbar = listToolbar(listing),
		hasPill = layout.tile == null && notice == null,
		reflection = { entry?.card?.let { listing.reflectionOf(it) } },
		legend = {
			val current = entry
			when {
				notice != null -> null
				current != null && layout.hasPosition -> {
					val overflows = layout.placement(columns).overflows(current.total)
					Legend(listing.legend.orEmpty(), current.index, current.total, hasTrack = overflows)
				}
				else -> listing.legend?.let { Legend(it) }
			}
		},
		onSelectTab = onSelectTab,
		onToolbar = { openSheet = it },
	) { scope ->
		val onFocus = { key: String -> focusedKeys += place to key }
		when {
			notice != null -> NoticePanel(notice, Modifier.padding(start = RailWidth.px), onExit = scope::leave) {
				when {
					content is BrowseContent.Offline || content is BrowseContent.Failed -> actions.onRetry()
					listing.filter != null && listing.filter.activeCount > 0 -> actions.onFilter(listing.filter.cleared())
					else -> onEmpty()
				}
			}
			content is BrowseContent.Rows -> Recommendations(content.rows, scope, actions, onFocus)
			// Another order or number of columns is another list: it starts from the top.
			else -> key(order, columns) { Grid(content, layout, columns, scope, actions, onFocus) }
		}
	}
	ListSheet(openSheet, listing, actions, onDismiss = { openSheet = null })
}

@Composable
private fun BoxScope.Grid(
	content: BrowseContent,
	layout: ListingLayout,
	columns: Int,
	scope: BrowseScope,
	actions: BrowseActions,
	onFocus: (String) -> Unit,
) {
	val placement = layout.placement(columns)
	when {
		layout == ListingLayout.Rows -> Recommendations(LoadingRows, scope, actions, onFocus)
		layout.tile != null -> TileGrid(
			tiles = (content as? BrowseContent.Tiles)?.tiles,
			style = layout.tile,
			placement = placement,
			scope = scope,
			onFocus = { onFocus(it.id) },
			onShow = actions.onShow,
			onOpen = actions.onOpenTile,
		)
		else -> LibraryGrid(
			library = (content as? BrowseContent.Items)?.library ?: LoadingItems,
			placement = placement,
			metrics = layout.metrics(columns),
			scope = scope,
			actions = GridActions(
				onFocus = { _, card ->
					onFocus(card.id)
					actions.onFocus(card)
				},
				onShow = { if (content is BrowseContent.Items) actions.onShow(it) },
				onOpen = actions.onOpen,
				onLongPress = actions.onLongPress,
			),
		)
	}
}

@Composable
private fun Recommendations(rows: List<MediaRow>, scope: BrowseScope, actions: BrowseActions, onFocus: (String) -> Unit) {
	RowStack(
		rows = rows,
		group = rememberRowStackGroup(rows),
		placement = RowPlacement.Browse,
		top = 298,
		clipTop = 282,
		spacing = { if (it == RowStyle.Poster) 28 else 36 },
		onExit = scope::leave,
		onFocus = { row, card ->
			onFocus(entryKey(row, card))
			actions.onFocus(card)
		},
		onEndReached = actions.onRowEnd,
		onLongPress = actions.onLongPress?.let { { _, card -> it(card) } },
		onPress = { _, card -> actions.onOpen(card) },
	)
}

/** The focused entry of a list and its place in it. */
internal class Entry(val index: Int, val total: Int, val card: MediaCard?)

/** The entry with [key], or the first one while nothing has been focused or when it is gone. */
internal fun BrowseContent.entry(key: String?): Entry? = when (this) {
	is BrowseContent.Rows -> {
		val cards = rows.flatMap { row -> row.cards.map { entryKey(row, it) to it } }
		(cards.firstOrNull { it.first == key } ?: cards.firstOrNull())?.let { Entry(0, cards.size, it.second) }
	}
	is BrowseContent.Items -> library.items.let { items ->
		val index = items.indexOfFirst { it != null && it.id == key }.coerceAtLeast(0)
		if (items.isEmpty()) null else Entry(index, items.size, items[index])
	}
	is BrowseContent.Tiles -> if (tiles.isEmpty()) null else Entry(tiles.indexOfFirst { it.id == key }.coerceAtLeast(0), tiles.size, null)
	else -> null
}

/** The same title can be in several rows, with other facts in each of them. */
internal fun entryKey(row: MediaRow, card: MediaCard) = "${row.id}/${card.id}"

/** Best description of [card] so far. A card without one still gets its title into the pill. */
internal fun BrowseListing.reflectionOf(card: MediaCard): Reflection =
	details?.takeIf { it.id == card.id }
		// The same title can be in a row of posters and in one of wide pictures.
		?.let { details -> card.reflection?.let { details.copy(art = it.art, artShape = it.artShape) } ?: details }
		?: card.reflection
		?: Reflection(card.id, card.title, listOfNotNull(card.meta), art = card.art)

internal val LoadingItems = LibraryItems(List(24) { null })
private val LoadingRows = listOf(
	MediaRow("loading-1", "", style = RowStyle.Landscape, isLoading = true),
	MediaRow("loading-2", "", isLoading = true),
)
