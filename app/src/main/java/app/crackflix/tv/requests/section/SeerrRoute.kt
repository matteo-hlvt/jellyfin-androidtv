package app.crackflix.tv.requests.section

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.seerr.browse.SeerrActions
import app.crackflix.tv.ui.seerr.browse.SeerrScreen
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import app.crackflix.tv.ui.seerr.link.SeerrAccessActions
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

/** The section of the request server: what there is to discover, and what the profile asked for. */
@Composable
fun SeerrRoute(route: Route.Seerr, actions: AppActions) {
	val viewModel = koinViewModel<SeerrViewModel> { parametersOf(route.tab) }
	val state by viewModel.state.collectAsStateWithLifecycle()
	// It covers the page without stopping it.
	val isAsleep by koinInject<InteractionTrackerViewModel>().visible.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel, isAsleep) {
		if (!isAsleep) viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}

	val access = viewModel.access
	BackHandler(enabled = state.access is SeerrAccess.InProgress) { access.cancel() }

	SeerrScreen(
		state,
		remember(viewModel, actions) {
			SeerrActions(
				onSearch = { actions.open(Route.SeerrSearch()) },
				onSelectTab = viewModel::onSelectTab,
				list = BrowseActions(
					onFocus = { viewModel.list?.onFocus(it.id) },
					onShow = { viewModel.list?.onShow(it) },
					onRowEnd = { viewModel.list?.onRowEnd(it.id) },
					onOpen = { card -> viewModel.list?.routeOf(card.id)?.let(actions::open) },
					onSort = viewModel::onSort,
					onFilter = viewModel::onFilter,
					onView = viewModel::onView,
					onRetry = viewModel::reload,
				),
				onRequestFilter = { viewModel.list?.onRequestFilter(it) },
				access = SeerrAccessActions(
					onCheckAgain = access::onCheckAgain,
					onConnect = access::onConnect,
					onNotNow = { actions.open(Route.Home) },
					onCancel = access::cancel,
					onContinue = access::onContinue,
				),
			)
		},
	)
}
