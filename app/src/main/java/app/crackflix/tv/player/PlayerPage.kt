package app.crackflix.tv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.ui.image.LocalArtworkLoader
import app.crackflix.tv.ui.player.PlayerController
import app.crackflix.tv.ui.player.PlayerOverlay
import app.crackflix.tv.ui.player.rememberPlayerController
import app.crackflix.tv.ui.shell.CrackflixWindow
import app.crackflix.tv.ui.theme.CrackflixTheme
import coil3.ImageLoader
import org.koin.compose.koinInject

/**
 * Everything on top of the video of [session].
 *
 * @param onController gets what handles the keys, for those that arrive elsewhere.
 */
@Composable
fun PlayerPage(session: PlayerSession, onController: (PlayerController) -> Unit) {
	val profiles = koinInject<ProfileRepository>()
	val images = koinInject<ImageLoader>()
	val appearance by profiles.appearance.collectAsStateWithLifecycle()
	val state by session.state.collectAsStateWithLifecycle()
	val controller = rememberPlayerController()
	SideEffect { onController(controller) }

	CrackflixTheme(appearance) {
		CompositionLocalProvider(LocalArtworkLoader provides images) {
			CrackflixWindow(background = Color.Transparent) {
				PlayerOverlay(state, session.timeline, session.actions, controller = controller)
			}
		}
	}
}
