package app.crackflix.tv.item

import android.content.ActivityNotFoundException
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.detail.CollectionDetailScreen
import app.crackflix.tv.ui.detail.DetailActions
import app.crackflix.tv.ui.detail.DetailLoadingScreen
import app.crackflix.tv.ui.detail.DetailProblemScreen
import app.crackflix.tv.ui.detail.EpisodeDetailScreen
import app.crackflix.tv.ui.detail.MovieDetailScreen
import app.crackflix.tv.ui.detail.PersonDetailScreen
import app.crackflix.tv.ui.detail.SeriesDetailActions
import app.crackflix.tv.ui.detail.SeriesDetailScreen
import kotlinx.coroutines.delay
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.util.sdk.TrailerUtils
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.androidx.compose.koinViewModel
import org.koin.core.parameter.parametersOf
import timber.log.Timber
import kotlin.time.Duration.Companion.minutes

/** The page of something in the library: a movie, series, episode, person or collection. */
@Composable
fun ItemRoute(route: Route.Item, actions: AppActions) {
	val viewModel = koinViewModel<ItemViewModel> { parametersOf(route) }
	val page by viewModel.page.collectAsStateWithLifecycle()
	val context = LocalContext.current
	val lifecycle = LocalLifecycleOwner.current.lifecycle
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}
	LaunchedEffect(viewModel, actions) { viewModel.events.collect { actions.handle(it, context) } }
	LaunchedEffect(viewModel, lifecycle) {
		lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
			while (true) {
				delay(1.minutes)
				viewModel.onMinute()
			}
		}
	}

	val detailActions = remember(viewModel) {
		DetailActions(
			onAction = viewModel::onAction,
			onVersion = viewModel::onVersion,
			onTrailer = viewModel::onTrailer,
			onPlaylist = viewModel.playlists::addTo,
			onCreatePlaylist = viewModel.playlists::create,
			onCard = viewModel::onCard,
			onSheet = { if (it == ItemAction.Playlist) viewModel.playlists.load() },
		)
	}
	val seriesActions = remember(viewModel, actions) {
		SeriesDetailActions(
			page = detailActions,
			onSeason = viewModel.seasons::open,
			onEpisode = viewModel::onEpisode,
			onEpisodeDetails = { viewModel.onEpisode(it, details = true) },
			onSeasonNotice = {
				when {
					viewModel.seasons.isSignedOut(it) -> actions.switchProfile()
					it == SeriesPageMapper.FailedSeasons -> viewModel.retry()
					else -> viewModel.seasons.retry(it)
				}
			},
		)
	}
	when (val shown = page) {
		is ItemPage.Loading -> DetailLoadingScreen(shown.layout, shown.breadcrumb)
		is ItemPage.Problem -> DetailProblemScreen(
			shown.problem,
			shown.breadcrumb,
			onRetry = viewModel::retry,
			onSignIn = actions::switchProfile,
			onBack = actions::back,
		)
		is ItemPage.Movie -> MovieDetailScreen(shown.state, detailActions)
		is ItemPage.Series -> SeriesDetailScreen(shown.state, seriesActions)
		is ItemPage.Episode -> EpisodeDetailScreen(shown.state, detailActions)
		is ItemPage.Person -> PersonDetailScreen(shown.state, detailActions)
		is ItemPage.Collection -> CollectionDetailScreen(shown.state, detailActions)
	}
}

private fun AppActions.handle(event: ItemEvent, context: Context) = when (event) {
	is ItemEvent.Play -> play(event.id, event.from, event.shuffle)
	is ItemEvent.ExternalTrailer -> openTrailer(event.item, context)
	is ItemEvent.OpenItem -> open(event.item)
	is ItemEvent.OpenPage -> open(event.route)
	is ItemEvent.OpenOriginal -> replace(Destinations.originalItemDetails(event.id))
	is ItemEvent.Confirm -> confirm(event.message)
	is ItemEvent.Fail -> fail(event.message)
	ItemEvent.Leave -> back()
}

internal fun AppActions.openTrailer(item: BaseItemDto, context: Context) {
	try {
		TrailerUtils.getExternalTrailerIntent(context, item)?.let(context::startActivity) ?: fail(R.string.crackflix_item_trailer_failed)
	} catch (error: ActivityNotFoundException) {
		Timber.w(error, "Unable to open a trailer")
		fail(R.string.crackflix_item_trailer_failed)
	}
}
