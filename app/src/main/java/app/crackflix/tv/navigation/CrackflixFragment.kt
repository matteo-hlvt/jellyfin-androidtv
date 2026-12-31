package app.crackflix.tv.navigation

import android.os.Bundle
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.fragment.app.viewModels
import androidx.fragment.compose.content
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.crackflix.tv.CrackflixApp
import kotlinx.serialization.json.Json
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.fragmentDestination

/**
 * Hosts the Crackflix pages inside the navigation of the original client. The first one is the root of the app. Others lie on top
 * of a screen of the original client that opened, for example, the details of an item.
 */
class CrackflixFragment : Fragment() {
	private val navigator by viewModels<CrackflixNavigator> {
		viewModelFactory { initializer { CrackflixNavigator(createSavedStateHandle()) } }
	}

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?) = content {
		CrackflixApp(navigator)
	}

	companion object {
		fun destination(route: Route = Route.Home): Destination.Fragment = fragmentDestination<CrackflixFragment> {
			putString(CrackflixNavigator.ArgumentRoute, Json.encodeToString(route))
		}
	}
}
