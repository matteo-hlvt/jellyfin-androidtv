package app.crackflix.tv.requests.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.search.rememberSearchActions
import app.crackflix.tv.search.rememberVoice
import app.crackflix.tv.search.toVoiceSearch
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.search.SeerrSearchActions
import app.crackflix.tv.ui.search.SeerrSearchScreen
import app.crackflix.tv.ui.search.SeerrSearchState
import app.crackflix.tv.ui.seerr.browse.SeerrSearchTab
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.seerr.browse.seerrTabs
import org.jellyfin.androidtv.R
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf

/** Search for titles and people on the request server. */
@Composable
fun SeerrSearchRoute(route: Route.SeerrSearch, actions: AppActions) {
	val viewModel = koinViewModel<SeerrSearchViewModel> { parametersOf(route.query) }
	val search by viewModel.search.state.collectAsStateWithLifecycle()
	val connection by viewModel.connection.collectAsStateWithLifecycle()
	val mustLeave by viewModel.mustLeave.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}
	LaunchedEffect(mustLeave) {
		if (mustLeave) actions.open(Route.Seerr())
	}

	val voice = rememberVoice(viewModel.search, actions)
	val searchActions = rememberSearchActions(viewModel.search, actions, voice)
	SeerrSearchScreen(
		state = SeerrSearchState(
			title = PageTitle(
				text = stringResource(R.string.crackflix_request_search_title),
				detail = stringResource(R.string.crackflix_request_search_source),
				status = connection,
			),
			tabs = seerrTabs(),
			selectedTab = SeerrSearchTab,
			search = search.copy(voice = voice.toVoiceSearch()),
		),
		actions = remember(searchActions, actions) {
			SeerrSearchActions(searchActions, onSelectTab = { actions.open(Route.Seerr(SeerrTab.valueOf(it))) })
		},
	)
}
