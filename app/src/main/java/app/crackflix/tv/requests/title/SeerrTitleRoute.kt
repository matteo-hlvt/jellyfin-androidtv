package app.crackflix.tv.requests.title

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.item.openTrailer
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.seerr.detail.SeerrTitleLoadingScreen
import app.crackflix.tv.ui.seerr.detail.SeerrTitleProblemScreen
import app.crackflix.tv.ui.seerr.detail.SeerrTitleScreen
import org.jellyfin.androidtv.util.sdk.TrailerUtils
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaUrl
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import java.util.UUID

/** A movie or series on the request server, and the way to ask for it. */
@Composable
fun SeerrTitleRoute(route: Route.SeerrTitle, actions: AppActions) {
	val viewModel = koinViewModel<SeerrTitleViewModel> { parametersOf(route) }
	val page by viewModel.page.collectAsStateWithLifecycle()
	// The menu opens by itself once, however often the page has to load again.
	var asks by rememberSaveable { mutableStateOf(route.asks) }
	val context = LocalContext.current
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}
	LaunchedEffect(viewModel, actions) {
		viewModel.events.collect { event ->
			when (event) {
				is SeerrTitleEvent.Play -> actions.play(event.id)
				is SeerrTitleEvent.Trailer -> actions.openTrailer(trailer(event.youtubeKey), context)
				is SeerrTitleEvent.Open -> actions.open(event.route)
			}
		}
	}
	when (val shown = page) {
		is SeerrTitlePage.Loading -> SeerrTitleLoadingScreen(shown.breadcrumb)
		is SeerrTitlePage.Problem ->
			SeerrTitleProblemScreen(shown.problem, shown.breadcrumb, onRetry = viewModel::retry, onBack = actions::back)

		is SeerrTitlePage.Title -> {
			SeerrTitleScreen(shown.state, viewModel.actions, asks = asks)
			LaunchedEffect(Unit) { asks = false }
		}
	}
}

/** Whether another app can show the trailer. */
internal fun hasTrailer(context: Context, youtubeKey: String): Boolean =
	TrailerUtils.getExternalTrailerIntent(context, trailer(youtubeKey)) != null

/** The original client looks for trailers in items. */
private fun trailer(youtubeKey: String) = BaseItemDto(
	id = UUID(0, 0),
	type = BaseItemKind.TRAILER,
	remoteTrailers = listOf(MediaUrl(url = "https://youtube.com/watch?v=$youtubeKey")),
)
