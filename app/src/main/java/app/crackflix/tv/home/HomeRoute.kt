package app.crackflix.tv.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.ui.home.HomeActions
import app.crackflix.tv.ui.home.HomeScreen
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.NoticeKind
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.sdk.model.api.MediaType
import org.koin.androidx.compose.koinViewModel

@Composable
fun HomeRoute(actions: AppActions) {
	val viewModel = koinViewModel<HomeViewModel>()
	val state by viewModel.state.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}

	val homeActions = remember(viewModel, actions) {
		fun open(row: MediaRow, card: MediaCard) {
			val item = viewModel.itemOf(card) ?: return
			// The queue in the libraries row is already playing.
			if (row.id == HomeViewModel.LibraryRow && item.mediaType == MediaType.AUDIO) actions.open(Destinations.nowPlaying)
			else actions.open(item)
		}
		HomeActions(
			onFocus = viewModel::onFocus,
			onSelect = { row, card ->
				val item = viewModel.itemOf(card)
				if (card.playable && item != null && row.id != HomeViewModel.LibraryRow) actions.play(item.id) else open(row, card)
			},
			onDetails = ::open,
			onNotice = { if (viewModel.state.value.notice?.kind == NoticeKind.Locked) actions.switchProfile() else viewModel.retry() },
		)
	}
	HomeScreen(state, homeActions)
}
