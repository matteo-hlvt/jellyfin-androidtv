package app.crackflix.tv.calendar

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.requests.route
import app.crackflix.tv.ui.calendar.CalendarActions
import app.crackflix.tv.ui.calendar.CalendarScreen
import org.koin.androidx.compose.koinViewModel

/** What comes out when. */
@Composable
fun CalendarRoute(actions: AppActions) {
	val viewModel = koinViewModel<CalendarViewModel>()
	val state by viewModel.state.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}

	val calendarActions = remember(viewModel, actions) {
		CalendarActions(
			onShow = viewModel::show,
			onOpen = { shown ->
				val release = viewModel.releaseOf(shown.id)
				val item = release?.item
				if (item != null) actions.open(item) else release?.request?.let { actions.open(it.route) }
			},
			onFocus = { viewModel.onFocus(it.id) },
			onFilter = viewModel::onFilter,
			onRetry = { if (!viewModel.retry()) actions.switchProfile() },
		)
	}
	CalendarScreen(state, calendarActions)
}
