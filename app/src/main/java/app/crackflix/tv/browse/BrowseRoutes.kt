package app.crackflix.tv.browse

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.library.ItemMenu
import app.crackflix.tv.navigation.CategoryKind
import app.crackflix.tv.navigation.LibraryKind
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.browse.CategoryActions
import app.crackflix.tv.ui.browse.CategoryScreen
import app.crackflix.tv.ui.browse.FavoritesActions
import app.crackflix.tv.ui.browse.FavoritesScreen
import app.crackflix.tv.ui.browse.FavoritesTab
import app.crackflix.tv.ui.browse.LibraryActions
import app.crackflix.tv.ui.browse.LibraryScreen
import app.crackflix.tv.ui.browse.LibraryTab
import app.crackflix.tv.ui.component.TileCard
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

@Composable
fun LibraryRoute(library: LibraryKind, tab: LibraryTab?, actions: AppActions) {
	val viewModel = koinViewModel<LibraryViewModel> { parametersOf(library, tab) }
	val state by viewModel.state.collectAsStateWithLifecycle()
	val list = browseActions(viewModel, actions) { tile ->
		val item = viewModel.tabs.source.itemOf(tile.id) ?: return@browseActions
		when (viewModel.state.value.selectedTab) {
			LibraryTab.Genres -> actions.open(Route.Category(library, CategoryKind.Genre, item.id, tile.title))
			LibraryTab.Studios -> actions.open(Route.Category(library, CategoryKind.Studio, item.id, tile.title))
			else -> actions.open(item)
		}
	}
	LibraryScreen(state, remember(list) { LibraryActions(viewModel.tabs::select, list) })
}

@Composable
fun CategoryRoute(category: Route.Category, actions: AppActions) {
	val viewModel = koinViewModel<CategoryViewModel> { parametersOf(category) }
	val state by viewModel.state.collectAsStateWithLifecycle()
	val list = browseActions(viewModel, actions)
	CategoryScreen(state, remember(list) { CategoryActions({ tab -> actions.open(category.library.route(tab)) }, list) })
}

@Composable
fun FavoritesRoute(actions: AppActions) {
	val viewModel = koinViewModel<FavoritesViewModel>()
	val state by viewModel.state.collectAsStateWithLifecycle()
	val list = browseActions(viewModel, actions)
	val favorites = remember(list) {
		FavoritesActions(
			onSelectTab = viewModel.tabs::select,
			onBrowse = { tab ->
				val isShows = tab == FavoritesTab.Shows || tab == FavoritesTab.Episodes
				actions.open((if (isShows) LibraryKind.Shows else LibraryKind.Movies).route(LibraryTab.Library))
			},
			list = list,
		)
	}
	FavoritesScreen(state, favorites)
}

private fun LibraryKind.route(tab: LibraryTab) = if (this == LibraryKind.Movies) Route.Movies(tab) else Route.Shows(tab)

/** Keeps [viewModel] up to date while the page is on screen, and connects everything its lists have in common. */
@Composable
private fun browseActions(viewModel: BrowseViewModel<*>, actions: AppActions, onOpenTile: (TileCard) -> Unit = {}): BrowseActions {
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}

	var menu by remember { mutableStateOf<BaseItemDto?>(null) }
	menu?.let { item -> ItemMenu(item, actions, onChange = viewModel.tabs::reload, onDismiss = { menu = null }) }

	return remember(viewModel, actions) {
		val tabs = viewModel.tabs
		BrowseActions(
			onFocus = { tabs.source.onFocus(it.id) },
			onShow = { tabs.source.onShow(it) },
			onRowEnd = { tabs.source.onRowEnd(it) },
			onOpen = { card ->
				val item = tabs.source.itemOf(card.id)
				when {
					item == null -> Unit
					card.playable -> actions.play(item.id)
					else -> actions.open(item)
				}
			},
			onLongPress = { card -> menu = tabs.source.itemOf(card.id)?.takeIf { it.type != BaseItemKind.PERSON } },
			onOpenTile = onOpenTile,
			onSort = tabs::onSort,
			onFilter = tabs::onFilter,
			onView = tabs::onView,
			onRetry = { if (tabs.isSignedOut) actions.switchProfile() else tabs.reload() },
		)
	}
}
