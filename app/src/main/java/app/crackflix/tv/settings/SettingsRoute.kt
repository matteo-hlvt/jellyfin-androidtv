package app.crackflix.tv.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.settings.SettingsActions
import app.crackflix.tv.ui.settings.SettingsScreen
import org.jellyfin.androidtv.R
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.viewmodel.koinActivityViewModel
import org.jellyfin.androidtv.ui.settings.compat.SettingsViewModel as OriginalSettings

@Composable
fun SettingsRoute(route: Route.Settings, actions: AppActions) {
	val viewModel = koinViewModel<SettingsViewModel>()
	val original = koinActivityViewModel<OriginalSettings>()
	val state by viewModel.state.collectAsStateWithLifecycle()
	val isOriginalOpen by original.visible.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { }
	}
	LaunchedEffect(viewModel, actions) {
		viewModel.failures.collect { actions.fail(R.string.crackflix_settings_not_saved) }
	}
	// Both work on the same preferences.
	LaunchedEffect(viewModel, isOriginalOpen) {
		if (!isOriginalOpen) viewModel.refresh()
	}

	val settingsActions = remember(viewModel, original, actions) {
		SettingsActions(
			onToggle = { id, checked -> viewModel.onChange(id, SettingsChange.Toggle(checked)) },
			onChoose = { id, option -> viewModel.onChange(id, SettingsChange.Choose(option)) },
			onSlide = { id, position -> viewModel.onChange(id, SettingsChange.Slide(position)) },
			onReset = { id -> viewModel.onChange(id, SettingsChange.Reset) },
			onTheme = viewModel::onTheme,
			onAccent = viewModel::onAccent,
			onAction = { id ->
				when (id) {
					SettingsAction.SwitchProfile -> actions.switchProfile()
					SettingsAction.SignOut -> {
						viewModel.signOut()
						actions.switchProfile()
					}

					SettingsAction.ConnectRequests -> actions.open(Route.Seerr())
					SettingsAction.Original, SettingsAction.Licences -> original.show()
					else -> viewModel.onAction(id)
				}
			},
			onUpdate = viewModel::onUpdate,
			onNotice = { viewModel.retry() },
		)
	}
	SettingsScreen(route.section?.let { state.copy(initialSection = it) } ?: state, settingsActions)
}
