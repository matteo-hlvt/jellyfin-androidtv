package app.crackflix.tv.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.intro.IntroPhase
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.UpdateDialog
import app.crackflix.tv.ui.shell.LocalOverlayHost
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.settings.compat.SettingsViewModel
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinActivityViewModel

private data class Offer(val release: Release, val ready: Boolean)

/** Present updates on the browsing screen, after the intro and any open dialog have gone away. */
@Composable
fun UpdateNotice(actions: AppActions) {
	val updates = koinInject<UpdateRepository>()
	if (!updates.isAvailable) return
	val intro = koinInject<Intro>()
	val screensaver = koinInject<InteractionTrackerViewModel>()
	val settings = koinActivityViewModel<SettingsViewModel>()
	val focus = LocalFocusHost.current
	val overlays = checkNotNull(LocalOverlayHost.current)
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	var offer by remember { mutableStateOf<Offer?>(null) }
	LaunchedEffect(updates, lifecycle, overlays) {
		val dialogOpen = snapshotFlow { overlays.isOpen }
		lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
			launch { updates.keepLooking() }
			updates.state.collectLatest { state ->
				val release = when (state) {
					is UpdateState.Available -> state.release
					is UpdateState.Ready -> state.release
					else -> return@collectLatest
				}
				if (!updates.shouldPrompt(release)) return@collectLatest
				combine(intro.phase, screensaver.visible, settings.visible, dialogOpen) { phase, asleep, original, busy ->
					phase == IntroPhase.Over && !asleep && !original && !busy
				}.first { it }
				offer = Offer(release, ready = state is UpdateState.Ready)
				try {
					awaitCancellation()
				} finally {
					offer = null
				}
			}
		}
	}

	val current = offer ?: return
	fun later() {
		updates.defer(current.release)
		offer = null
	}
	UpdateDialog(
		version = current.release.versionName,
		onLater = ::later,
		onView = {
			later()
			// The new page should take focus even when the dialog opened over the side menu.
			focus.release()
			actions.open(Route.Settings(SettingsSectionId.Update))
		},
		onInstall = if (current.ready) {
			{ if (updates.state.value == UpdateState.Ready(current.release)) updates.install() }
		} else null,
	)
}
