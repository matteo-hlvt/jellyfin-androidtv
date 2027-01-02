package app.crackflix.tv.login

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.fragment.compose.content
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.ui.icon.MoonLogo
import app.crackflix.tv.ui.icon.Wordmark
import app.crackflix.tv.ui.image.LocalArtworkLoader
import app.crackflix.tv.ui.shell.CrackflixWindow
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import coil3.ImageLoader
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.startup.UserLoginViewModel
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import org.koin.android.ext.android.inject
import org.koin.androidx.viewmodel.ext.android.viewModel
import org.koin.core.parameter.parametersOf
import java.util.UUID

/** Everything before somebody is signed in. The activity around it moves on by itself once there is a session. */
class SignInFragment : Fragment() {
	private val viewModel by viewModel<SignInViewModel> {
		parametersOf(*listOfNotNull(arguments?.getString(ArgumentServer)?.toUUIDOrNull()).toTypedArray())
	}
	private val login by viewModel<UserLoginViewModel>()
	private val deployment by inject<Deployment>()
	private val intro by inject<Intro>()
	private val images by inject<ImageLoader>()

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		CrackflixTheme {
			CompositionLocalProvider(LocalArtworkLoader provides images) {
				CrackflixWindow { SignInRoute(viewModel, login, deployment, intro) }
			}
		}
	}

	companion object {
		private const val ArgumentServer = "server"

		/** Starts with the server [id], which this TV used before. */
		fun arguments(id: UUID) = bundleOf(ArgumentServer to id.toString())
	}
}

/** Shown while the app restores the last session. */
class SplashFragment : Fragment() {
	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content { SplashPage() }
}

/** The start screen. */
@Composable
fun SplashPage() = CrackflixTheme { CrackflixWindow { Splash() } }

@Composable
private fun Splash() {
	val name = stringResource(R.string.app_name_release)
	Column(
		modifier = Modifier
			.fillMaxSize()
			.clearAndSetSemantics { contentDescription = name },
		verticalArrangement = Arrangement.spacedBy(36.px, Alignment.CenterVertically),
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		MoonLogo(size = 132.px)
		Wordmark(height = 40.px)
	}
}
