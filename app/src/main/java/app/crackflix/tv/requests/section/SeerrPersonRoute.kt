package app.crackflix.tv.requests.section

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.requestRouteOf
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.seerr.browse.SeerrPersonScreen
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** A person with everything they were part of, whether or not it is in the library. */
@Composable
fun SeerrPersonRoute(route: Route.SeerrPerson, actions: AppActions) {
	val viewModel = koinViewModel<SeerrPersonViewModel> { parametersOf(route.tmdbId) }
	val state by viewModel.state.collectAsStateWithLifecycle()
	val hasNoAccess by viewModel.hasNoAccess.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}
	LaunchedEffect(hasNoAccess) {
		if (hasNoAccess) actions.open(Route.Seerr())
	}

	SeerrPersonScreen(
		state,
		remember(viewModel, actions) {
			BrowseActions(
				onFocus = { viewModel.onFocus(it.id) },
				onOpen = { card -> requestRouteOf(card.id)?.let(actions::open) },
				onSort = viewModel::onSort,
				onFilter = viewModel::onFilter,
				onView = viewModel::onView,
				onRetry = viewModel::reload,
			)
		},
	)
}
