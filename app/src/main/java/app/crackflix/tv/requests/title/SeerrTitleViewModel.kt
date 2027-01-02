package app.crackflix.tv.requests.title

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.requestRouteOf
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.seerr.detail.SeerrTitleActions
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.util.UUID
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What the page asks of the rest of the app. */
internal sealed interface SeerrTitleEvent {
	data class Play(val id: UUID) : SeerrTitleEvent
	data class Trailer(val youtubeKey: String) : SeerrTitleEvent
	data class Open(val route: Route) : SeerrTitleEvent
}

/**
 * The page of a movie or series on the request server, and the way to ask for it. Everything on it belongs to the login it was loaded
 * for: when that ends, the page starts over.
 */
@Suppress("LongParameterList")
internal class SeerrTitleViewModel(
	route: Route.SeerrTitle,
	private val server: RequestServer,
	private val sender: RequestSender,
	messages: RequestMessages,
	pages: TitlePageMapper,
	menus: RequestMenuMapper,
	progress: RequestProgressMapper,
	library: PlayableTitles,
	loaders: PageLoaderFactory,
	strings: Strings,
	profileName: () -> String,
	hasTrailer: (youtubeKey: String) -> Boolean,
) : ViewModel() {
	private val key = TitleKey(if (route.isMovie) MediaType.MOVIE else MediaType.SERIES, route.tmdbId)
	private val store = TitleStore(key, server, pages, route.request)
	val page: StateFlow<SeerrTitlePage> get() = store.page

	private val _events = Channel<SeerrTitleEvent>(Channel.UNLIMITED)
	val events: Flow<SeerrTitleEvent> = _events.receiveAsFlow()

	private val parts = TitleLoader(key, store, server, library, progress, profileName, hasTrailer, ::leave)
	private val loader = loaders.create(viewModelScope) {
		parts.load()
		invalidateUnlessComplete()
	}
	private val services = ServicePicker(key, store, server, viewModelScope)
	private val requests = TitleRequests(
		key, store, parts, services, menus, progress, server, sender, messages, strings, viewModelScope, ::leave,
	)

	private var isVisible = false
	private var hasLeft = false
	private var polling: Job? = null

	/** What the page can do by itself. The route adds the rest. */
	val actions = SeerrTitleActions(
		onPlay = { store.data.value.playable?.let { report(SeerrTitleEvent.Play(it.id)) } },
		onTrailer = { report(SeerrTitleEvent.Trailer(it)) },
		onCard = { _, card -> requestRouteOf(card.id)?.let { report(SeerrTitleEvent.Open(it)) } },
		onRowEnd = { row -> viewModelScope.launch { parts.loadMore(row.id) } },
		onRefresh = loader::reload,
		onDialog = requests::onDialog,
		onMenu = requests::onMenu,
		onOption = services::onOption,
		onRequest = requests::onRequest,
		onCheckRequest = requests::onCheck,
		onCancelRequest = requests::onCancel,
	)

	init {
		server.client?.state?.let { states ->
			states.onEach(::onState).launchIn(viewModelScope)
		}
		server.changes.onEach { onChange() }.launchIn(viewModelScope)
	}

	fun onShow() {
		isVisible = true
		hasLeft = false
		requests.onVisible(true)
		loader.onShow()
		polling = viewModelScope.launch {
			store.data.map(::interval).distinctUntilChanged().collectLatest { interval ->
				while (interval != null) {
					delay(interval)
					// What it finds can end the waiting, which must not end the reading.
					viewModelScope.launch { parts.refresh() }.join()
				}
			}
		}
	}

	fun onHide() {
		isVisible = false
		requests.onVisible(false)
		loader.onHide()
		polling?.cancel()
	}

	fun retry() {
		store.data.value.viewer?.let { viewer -> store.update(viewer.generation) { it.copy(problem = null) } }
		loader.reload()
	}

	private fun invalidateUnlessComplete() {
		if (!parts.isComplete) loader.invalidate()
	}

	/** Nothing of an earlier login or another account may stay on screen. */
	private fun onState(state: SeerrState) {
		val viewer = store.data.value.viewer ?: return
		val isSameAccount = state !is SeerrState.Linked || state.account.id == viewer.account.id
		if (viewer.generation == server.generation && isSameAccount) return
		parts.clear()
		if (state is SeerrState.ForProfile && isVisible) loader.reload() else loader.invalidate()
	}

	/** Something was requested or taken back, here or on another page. */
	private suspend fun onChange() {
		if (!isVisible) return loader.invalidate()
		viewModelScope.launch { parts.loadQuota() }
		parts.refresh()
	}

	/** The section says why the server cannot be used and what to do. Goes there once, and not from a page nobody looks at. */
	private fun leave() {
		loader.invalidate()
		if (!isVisible || hasLeft) return
		hasLeft = true
		report(SeerrTitleEvent.Open(Route.Seerr()))
	}

	private fun interval(data: TitleData): Duration? {
		val statuses = data.details?.run { seasons.map { it.status } + library.status }.orEmpty()
		return when {
			DisplayStatus.DOWNLOADING in statuses -> 15.seconds
			statuses.any { it.isUnderway } -> 1.minutes
			else -> null
		}
	}

	private fun report(event: SeerrTitleEvent) {
		_events.trySend(event)
	}

	override fun onCleared() = sender.watch(requests, null)
}
