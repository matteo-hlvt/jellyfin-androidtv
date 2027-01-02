package app.crackflix.tv

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.browse.CategoryRoute
import app.crackflix.tv.browse.FavoritesRoute
import app.crackflix.tv.browse.LibraryRoute
import app.crackflix.tv.calendar.CalendarRoute
import app.crackflix.tv.home.HomeRoute
import app.crackflix.tv.item.ItemRoute
import app.crackflix.tv.navigation.CrackflixNavigator
import app.crackflix.tv.navigation.LibraryKind
import app.crackflix.tv.navigation.NavigationStack
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.profile.ProfileRefresh
import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.requests.search.SeerrSearchRoute
import app.crackflix.tv.requests.section.SeerrPersonRoute
import app.crackflix.tv.requests.section.SeerrRoute
import app.crackflix.tv.requests.title.RequestOutcomes
import app.crackflix.tv.requests.title.SeerrTitleRoute
import app.crackflix.tv.search.SearchRoute
import app.crackflix.tv.settings.SettingsRoute
import app.crackflix.tv.ui.image.LocalArtworkLoader
import app.crackflix.tv.ui.shell.CrackflixShell
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.update.UpdateNotice
import coil3.ImageLoader
import org.koin.compose.koinInject

/** Everything behind the sign-in: the rail, and the page that [navigator] says is open. */
@Composable
fun CrackflixApp(navigator: CrackflixNavigator) {
	val profiles = koinInject<ProfileRepository>()
	val images = koinInject<ImageLoader>()
	val appearance by profiles.appearance.collectAsStateWithLifecycle()
	val badge by profiles.badge.collectAsStateWithLifecycle()
	val refresh = koinInject<ProfileRefresh>()
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	LaunchedEffect(refresh, lifecycle) { refresh.whileVisible(lifecycle) }

	CrackflixTheme(appearance) {
		CompositionLocalProvider(LocalArtworkLoader provides images) {
			// Before the shell, so everything in there gets to handle BACK first.
			BackHandler(enabled = navigator.canGoBack) { navigator.back() }

			// The actions need the message bar inside the shell, and the rail outside of it needs the actions.
			val actions = remember { mutableStateOf<AppActions?>(null) }
			CrackflixShell(
				selected = navigator.destination,
				profile = badge,
				isRoot = navigator.isRoot,
				onSelect = { destination -> actions.value?.open(destination) },
			) {
				val current = rememberAppActions(navigator).also { actions.value = it }
				RequestOutcomes(current)
				UpdateNotice(current)
				NavigationStack(navigator) { route -> Page(route, current) }
			}
		}
	}
}

@Composable
private fun Page(route: Route, actions: AppActions) = when (route) {
	Route.Home -> HomeRoute(actions)
	is Route.Search -> SearchRoute(route, actions)
	is Route.Movies -> LibraryRoute(LibraryKind.Movies, route.tab, actions)
	is Route.Shows -> LibraryRoute(LibraryKind.Shows, route.tab, actions)
	is Route.Category -> CategoryRoute(route, actions)
	Route.Favorites -> FavoritesRoute(actions)
	is Route.Settings -> SettingsRoute(route, actions)
	is Route.Item -> ItemRoute(route, actions)
	is Route.Seerr -> SeerrRoute(route, actions)
	is Route.SeerrSearch -> SeerrSearchRoute(route, actions)
	is Route.SeerrTitle -> SeerrTitleRoute(route, actions)
	is Route.SeerrPerson -> SeerrPersonRoute(route, actions)
	Route.Calendar -> CalendarRoute(actions)
}
