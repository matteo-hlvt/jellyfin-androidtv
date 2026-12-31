package app.crackflix.tv.item

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.library.ItemChanges
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.requestRouteOf
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.extensions.ticks
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.time.Clock
import java.time.Instant
import java.util.UUID
import kotlin.time.Duration

/**
 * The page of a movie, series, episode, person or collection.
 *
 * @param profile the profile that is signed in at the moment
 */
internal class ItemViewModel(
	private val route: Route.Item,
	library: LibraryRepository,
	private val repository: ItemPageRepository,
	private val changes: ItemChanges,
	private val dataRefreshService: DataRefreshService,
	private val strings: Strings,
	pages: ItemPageMapper,
	loaders: PageLoaderFactory,
	private val discovery: Discovery,
	hasExternalTrailer: (BaseItemDto) -> Boolean,
	private val profile: () -> UUID?,
	private val clock: Clock = Clock.systemUTC(),
) : ViewModel() {
	private val store = ItemStore(ItemDetails(kind = route.kind), pages)
	private val details get() = store.details
	val page: StateFlow<ItemPage> get() = store.page

	private val _events = Channel<ItemEvent>(Channel.UNLIMITED)
	val events: Flow<ItemEvent> = _events.receiveAsFlow()

	val seasons = ItemSeasons(store, repository, viewModelScope)
	val playlists = ItemPlaylists(store, repository, strings, viewModelScope, ::report)

	private val parts = ItemLoader(store, library, repository, seasons, hasExternalTrailer)
	private val loader = loaders.create(viewModelScope, ::load)

	/** A press that waits for the server can outlive the page. It is not for the profile that signed in meanwhile. */
	private val owner = profile()
	private val watched = Toggle(
		scope = viewModelScope,
		send = { profile() == owner && changes.setWatched(itemId, it) },
		show = { value -> store.update { it.copy(watched = value) } },
		// What was watched decides where a series goes on.
		onDone = { isDone -> if (isDone) loader.reload() else report(ItemEvent.Fail(R.string.crackflix_item_watched_failed)) },
	)
	private val favorite = Toggle(
		scope = viewModelScope,
		send = { profile() == owner && changes.setFavorite(itemId, it) },
		show = { value -> store.update { it.copy(favorite = value) } },
		onDone = { isDone -> if (!isDone) report(ItemEvent.Fail(R.string.crackflix_item_favorite_failed)) },
	)
	private val itemId get() = details.item?.id ?: route.id

	/** When the user last asked to play something from this page. */
	private var playedAt: Instant? = null
	private var choosing: Job? = null
	private var findingTrailer: Job? = null
	private var discovering: Job? = null
	private var isDiscoverOutdated = false
	private var isVisible = false
	private var isDeleting = false

	init {
		route.season?.let(seasons::startAt)
		discovery.changes.onEach { if (isVisible) discover() else isDiscoverOutdated = true }.launchIn(viewModelScope)
	}

	fun onShow() {
		val played = playedAt
		val stopped = dataRefreshService.lastPlayback
		if (played != null && stopped != null && stopped > played) {
			playedAt = null
			seasons.follow()
			store.update { it.copy(visit = it.visit + 1) }
		} else {
			store.redraw()
		}
		isVisible = true
		if (isDiscoverOutdated) discover()
		loader.onShow()
	}

	fun onHide() {
		isVisible = false
		findingTrailer?.cancel()
		loader.onHide()
	}

	/** Keeps "ends at" right while the page is on screen. */
	fun onMinute() = store.redraw()

	fun retry() {
		store.update { it.copy(problem = null) }
		loader.reload()
	}

	private suspend fun load() {
		val marks = listOf(watched, favorite).map { it to it.mark() }
		val original = parts.load(route.id) { marks.forEach { (toggle, mark) -> toggle.release(mark) } }
		if (original != null) report(ItemEvent.OpenOriginal(original))
		if (!parts.isComplete) loader.invalidate()
		discover()
	}

	/** The request server can take its time without keeping the page from refreshing. */
	private fun discover() {
		isDiscoverOutdated = false
		discovering?.cancel()
		discovering = viewModelScope.launch { discovery.load(details)?.let { part -> store.update { it.copy(discover = part) } } }
	}

	/** An action, a menu option, or a confirmed question. */
	@Suppress("CyclomaticComplexMethod")
	fun onAction(id: String) {
		val item = details.current ?: return
		val series = item.seriesId
		when (id) {
			// The player only knows the position of the version itself. See ItemDetails.remaining.
			ItemAction.Play -> play(playable, from = item.position.takeIf { details.version != null && details.version?.position == null })
			ItemAction.Restart -> play(playable, from = Duration.ZERO)
			ItemAction.Shuffle -> play(item.id, from = Duration.ZERO, shuffle = true)
			ItemAction.Trailer -> playTrailer(item)
			ItemAction.Watched -> watched.set(item.userData?.played != true)
			ItemAction.Favorite -> favorite.set(item.userData?.isFavorite != true)
			ItemAction.NextEpisode -> details.episode.next?.let { report(ItemEvent.OpenItem(it)) }
			ItemAction.PreviousEpisode -> details.episode.previous?.let { report(ItemEvent.OpenItem(it)) }
			ItemAction.Series -> series?.let { report(ItemEvent.OpenPage(Route.Item(it, BaseItemKind.SERIES))) }
			ItemAction.Season -> series?.let { report(ItemEvent.OpenPage(Route.Item(it, BaseItemKind.SERIES, season = item.seasonId))) }
			ItemAction.Tmdb -> item.tmdbId?.let { report(ItemEvent.OpenPage(Route.SeerrPerson(it))) }
			ItemAction.MoreSeasons -> item.tmdbId?.let { report(ItemEvent.OpenPage(Route.SeerrTitle(isMovie = false, it, asks = true))) }
			ItemAction.Delete -> delete()
		}
	}

	/** What the primary action plays: the episode a series goes on with, or the version of a title the user picked. */
	private val playable: UUID get() = details.nextEpisode?.id ?: details.shown?.id ?: itemId

	private fun play(id: UUID, from: Duration? = null, shuffle: Boolean = false) {
		playedAt = clock.instant()
		findingTrailer?.cancel()
		report(ItemEvent.Play(id, from, shuffle))
	}

	private fun playTrailer(item: BaseItemDto) {
		if ((item.localTrailerCount ?: 0) == 0) return report(ItemEvent.ExternalTrailer(item))
		findingTrailer?.cancel()
		findingTrailer = viewModelScope.launch {
			try {
				val trailer = (details.trailers ?: repository.trailers(item.id)).firstOrNull()
				report(if (trailer != null) ItemEvent.Play(trailer.id, Duration.ZERO) else ItemEvent.Fail(R.string.crackflix_item_trailer_failed))
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to load the trailers")
				report(ItemEvent.Fail(R.string.crackflix_item_trailer_failed))
			}
		}
	}

	/** One of several trailers. */
	fun onTrailer(id: String) {
		id.toUUIDOrNull()?.let { report(ItemEvent.Play(it, Duration.ZERO)) }
	}

	/** The last choice counts, also when an earlier one is still loading. */
	fun onVersion(source: String) {
		choosing?.cancel()
		choosing = viewModelScope.launch {
			if (parts.loadVersion(source)) parts.loadFile() else report(ItemEvent.Fail(R.string.crackflix_item_version_failed))
		}
	}

	fun onCard(row: MediaRow, card: MediaCard) {
		when (row.id) {
			ItemRow.Cast, ItemRow.Guests -> card.id.toUUIDOrNull()?.let { report(ItemEvent.OpenPage(Route.Item(it, BaseItemKind.PERSON))) }
			// Focus stays on the card, as after a trailer.
			ItemRow.Extras -> card.id.toUUIDOrNull()?.let { report(ItemEvent.Play(it)) }
			ItemRow.Discover -> requestRouteOf(card.id)?.let { report(ItemEvent.OpenPage(it)) }
			else -> store.itemOf(row, card)?.let { report(ItemEvent.OpenItem(it)) }
		}
	}

	/** Plays an episode of the open season. One that is not there yet, or [details] on any other, opens its page. */
	fun onEpisode(id: String, details: Boolean = false) {
		val episode = this.details.series.episodes.values.flatten().firstOrNull { it.id.toString() == id } ?: return
		if (details || !episode.isAvailable) report(ItemEvent.OpenItem(episode)) else play(episode.id)
	}

	private fun delete() {
		val item = details.shown ?: return
		if (isDeleting) return
		isDeleting = true
		viewModelScope.launch(start = CoroutineStart.UNDISPATCHED) {
			try {
				withContext(NonCancellable) { repository.delete(item.id) }
				report(ItemEvent.Confirm(strings[R.string.crackflix_item_deleted, item.name.orEmpty()]))
				report(ItemEvent.Leave)
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to delete an item")
				isDeleting = false
				report(ItemEvent.Fail(R.string.crackflix_item_delete_failed))
			}
		}
	}

	private fun report(event: ItemEvent) {
		_events.trySend(event)
	}
}

/** Where the profile stopped watching. */
private val BaseItemDto.position: Duration? get() = userData?.playbackPositionTicks?.takeIf { it > 0 }?.ticks
