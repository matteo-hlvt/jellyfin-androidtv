package app.crackflix.tv.ui.seerr.browse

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
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.GridActions
import app.crackflix.tv.ui.browse.LibraryGrid
import app.crackflix.tv.ui.browse.ListSheet
import app.crackflix.tv.ui.browse.LoadingItems
import app.crackflix.tv.ui.browse.entry
import app.crackflix.tv.ui.browse.entryKey
import app.crackflix.tv.ui.browse.listToolbar
import app.crackflix.tv.ui.browse.orderKey
import app.crackflix.tv.ui.browse.reflectionOf
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.BottomFade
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
import app.crackflix.tv.ui.component.ToolbarItem
import app.crackflix.tv.ui.component.rememberRowStackGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import app.crackflix.tv.ui.seerr.link.SeerrAccessScreen
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.DesignWidth
import app.crackflix.tv.ui.theme.px

/** Id of the first tab, which leads to the search page of the section. */
const val SeerrSearchTab = "search"

/** The tabs of the Seerr section, with the names of [SeerrTab] as ids. Its search page shows the same ones. */
@Composable
fun seerrTabs(): List<Tab> =
	listOf(Tab(SeerrSearchTab, stringResource(R.string.crackflix_seerr_browse_search), CrackflixIcons.Search)) +
		SeerrTab.entries.map { Tab(it.name, stringResource(it.label)) }

/**
 * Titles from Seerr and the requests of the signed-in profile. While requests are not possible, the page keeps its title and explains
 * why.
 */
@Composable
fun SeerrScreen(state: SeerrState, actions: SeerrActions, modifier: Modifier = Modifier) {
	val title = PageTitle(
		text = stringResource(state.selectedTab.title),
		detail = state.source,
		status = state.connection?.text,
		statusTone = state.connection?.tone ?: ChipTone.Neutral,
	)
	if (state.access == SeerrAccess.Ready) SeerrListing(title, state, actions, modifier)
	else SeerrAccessScreen(title, state.access, actions.access, modifier)
}

@Composable
private fun SeerrListing(title: PageTitle, state: SeerrState, actions: SeerrActions, modifier: Modifier) {
	val tab = state.selectedTab
	val isRequests = tab == SeerrTab.Requests
	val listing = if (isRequests) rememberRequestListing(state) else state.listing
	val content = listing.content
	val columns = CrackflixTheme.appearance.postersPerRow
	val notice = seerrNotice(tab, listing, state.requestFilter)
	val order = if (isRequests) "${state.requestFilter}/${listing.orderKey}" else listing.orderKey

	// The card the pill and the bottom line describe, remembered for every tab and order.
	var focusedKeys by rememberSaveable { mutableStateOf(emptyMap<String, String>()) }
	val place = "$tab/$order"
	// Read in lambdas only, so a focus move does not compose the whole page again.
	val entry by remember(content, place) { derivedStateOf { content.entry(focusedKeys[place]) } }
	var openSheet by rememberSaveable { mutableStateOf<String?>(null) }

	val legend = if (isRequests) requestLegend(state.requestFilter) else listing.legend
	BrowsePage(
		title = title,
		modifier = modifier,
		ambient = Ambient.Seerr,
		ambientArt = { entry?.card?.art },
		tabs = seerrTabs(),
		selectedTab = tab.name,
		toolbar = buildList {
			// Without any request there is nothing to filter.
			if (isRequests && notice?.offersDiscover != true) add(requestFilterItem(state.requestFilter))
			addAll(seerrToolbar(listing))
		},
		hasPill = notice == null,
		reflection = { entry?.card?.let { card -> listing.reflectionOf(card) } },
		legend = {
			val current = entry
			when {
				notice != null -> null
				current == null || tab == SeerrTab.Discover -> legend?.let { Legend(it) }
				else -> Legend(legend.orEmpty(), current.index, current.total, hasTrack = false)
			}
		},
		onSelectTab = { id ->
			if (id == SeerrSearchTab) actions.onSearch()
			else if (id != tab.name) actions.onSelectTab(SeerrTab.valueOf(id))
		},
		onToolbar = { openSheet = it },
	) { scope ->
		val onFocus = { key: String -> focusedKeys += place to key }
		when {
			notice != null -> NoticePanel(notice.notice, Modifier.padding(start = RailWidth.px), onExit = scope::leave) {
				notice.run(actions, listing)
			}
			tab == SeerrTab.Discover ->
				DiscoverRows((content as? BrowseContent.Rows)?.rows ?: LoadingRows, scope, actions.list, onFocus)
			else -> TitleGrid(content, order, GridPlacement.posters(columns), Cards.posters(columns), scope, actions.list, onFocus)
		}
		if (isRequests) QuotaLines(state.quotas, scope.header)
		// The page leaves the edge free for the letters of the quick jump, which these lists do not have.
		BottomFade(start = DesignWidth - LettersWidth)
	}

	if (openSheet == RequestFilterSheet) {
		RequestFilterSheet(state.requestFilter, onSelect = actions.onRequestFilter, onDismiss = { openSheet = null })
	} else {
		ListSheet(openSheet, listing, actions.list, onDismiss = { openSheet = null })
	}
}

@Composable
private fun DiscoverRows(rows: List<MediaRow>, scope: BrowseScope, actions: BrowseActions, onFocus: (String) -> Unit) {
	RowStack(
		rows = rows,
		group = rememberRowStackGroup(rows),
		placement = RowPlacement.Browse,
		top = 298,
		clipTop = 290,
		spacing = { 10 },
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

/** The controls of a list. All of them open a sheet, so the order carries a chevron instead of its direction. */
@Composable
internal fun seerrToolbar(listing: BrowseListing): List<ToolbarItem> {
	val items = listToolbar(listing)
	return if (listing.sort?.field == null) items else listOf(items.first().copy(icon = CrackflixIcons.ChevronDown)) + items.drop(1)
}

/** The grid of a list, or placeholders in its place. Another [order] is another list: it starts from the top. */
@Composable
internal fun BoxScope.TitleGrid(
	content: BrowseContent,
	order: String,
	placement: GridPlacement,
	metrics: CardMetrics,
	scope: BrowseScope,
	actions: BrowseActions,
	onFocus: (String) -> Unit,
) {
	key(order, placement.columns) {
		LibraryGrid(
			library = (content as? BrowseContent.Items)?.library ?: LoadingItems,
			placement = placement,
			metrics = metrics,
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

private const val LettersWidth = 52
private val LoadingRows = List(2) { MediaRow("loading-$it", "", isLoading = true) }
