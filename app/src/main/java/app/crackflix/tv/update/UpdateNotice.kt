package app.crackflix.tv.update

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.text.Strings
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.koin.compose.koinInject

/** Looks for updates while the app is on the screen, and says once when one can be installed. */
@Composable
fun UpdateNotice(actions: AppActions) {
	val updates = koinInject<UpdateRepository>()
	val strings = koinInject<Strings>()
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	LaunchedEffect(updates, lifecycle, actions) {
		lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
			launch { updates.keepLooking() }
			updates.state.filterIsInstance<UpdateState.Ready>().collect { ready ->
				if (updates.announce(ready.release)) actions.confirm(strings[R.string.crackflix_update_ready, ready.release.versionName])
			}
		}
	}
}
