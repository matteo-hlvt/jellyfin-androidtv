package app.crackflix.tv.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.crackflix.tv.AppActions
import app.crackflix.tv.library.ItemChanges
import app.crackflix.tv.library.toggleFavorite
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.search.SearchActions
import app.crackflix.tv.ui.search.SearchContent
import app.crackflix.tv.ui.search.SearchScreen
import app.crackflix.tv.ui.search.VoiceSearch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.util.speech.SpeechRecognizerState
import org.jellyfin.androidtv.util.speech.SpeechRecognizerStatus
import org.jellyfin.androidtv.util.speech.rememberSpeechRecognizer
import org.jellyfin.androidtv.util.speech.rememberSpeechRecognizerAvailability
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import org.koin.core.parameter.parametersOf

@Composable
fun SearchRoute(route: Route.Search, actions: AppActions) {
	val viewModel = koinViewModel<SearchViewModel> { parametersOf(route.query) }
	val state by viewModel.state.collectAsStateWithLifecycle()
	LifecycleStartEffect(viewModel) {
		viewModel.onShow()
		onStopOrDispose { viewModel.onHide() }
	}

	val voice = rememberVoice(viewModel, actions)
	SearchScreen(state.copy(voice = voice.toVoiceSearch()), rememberSearchActions(viewModel, actions, voice))
}

/** What the remote does on a search page, whatever it searches in. */
@Composable
internal fun rememberSearchActions(viewModel: SearchViewModel, actions: AppActions, voice: SpeechRecognizerState?): SearchActions {
	val changes = koinInject<ItemChanges>()
	val currentVoice by rememberUpdatedState(voice)
	return remember(viewModel, actions) {
		fun open(card: MediaCard) {
			val target = viewModel.targetOf(card) ?: return
			viewModel.onFound()
			when (target) {
				is SearchTarget.InLibrary -> actions.open(target.item)
				is SearchTarget.OnPage -> actions.open(target.route)
			}
		}
		SearchActions(
			onQueryChange = viewModel::onQueryChange,
			onVoice = { currentVoice?.run { if (status is SpeechRecognizerStatus.Listening) stopListening() else startListening() } },
			onClearRecent = viewModel::clearRecent,
			onSelect = { _, card -> open(card) },
			onTopAction = { top, action ->
				val target = viewModel.targetOf(top.card)
				val item = when (target) {
					is SearchTarget.InLibrary -> target.item
					is SearchTarget.OnPage -> target.item
					null -> null
				}
				val title = (target as? SearchTarget.OnPage)?.route as? Route.SeerrTitle
				when {
					action == SearchAction.Play && item != null -> {
						viewModel.onFound()
						actions.play(item.id)
					}

					action == SearchAction.Request && title != null -> {
						viewModel.onFound()
						actions.open(title.copy(asks = true))
					}

					action == SearchAction.Favorite && item != null -> actions.toggleFavorite(item, changes, viewModel::refresh)
					else -> open(top.card)
				}
			},
			onEndReached = viewModel::onRowEnd,
			onNotice = { if (viewModel.state.value.content is SearchContent.Blocked) actions.switchProfile() else viewModel.retry() },
			onRowNotice = { viewModel.retryRow() },
		)
	}
}

/** Speech as a way to type, or null on a television that does not understand any. */
@Composable
internal fun rememberVoice(viewModel: SearchViewModel, actions: AppActions): SpeechRecognizerState? {
	if (!rememberSpeechRecognizerAvailability()) return null
	return rememberSpeechRecognizer(
		onResult = { viewModel.onSpoken(it, isFinal = true) },
		onPartialResult = { viewModel.onSpoken(it, isFinal = false) },
		onError = { status ->
			when (status) {
				is SpeechRecognizerStatus.Error -> actions.fail(R.string.speech_error_unknown)
				is SpeechRecognizerStatus.PermissionDenied -> actions.fail(R.string.speech_error_no_permission)
				SpeechRecognizerStatus.Unavailable -> actions.fail(R.string.speech_error_unavailable)
				else -> Unit
			}
		},
	)
}

internal fun SpeechRecognizerState?.toVoiceSearch() = when (this?.status) {
	null, SpeechRecognizerStatus.Unavailable -> VoiceSearch.Unavailable
	is SpeechRecognizerStatus.Listening -> VoiceSearch.Listening
	else -> VoiceSearch.Ready
}
