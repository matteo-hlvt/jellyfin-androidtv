package app.crackflix.tv.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.data.model.DataRefreshService
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.time.Duration.Companion.seconds

/** Creates the [PageLoader] of a page. */
class PageLoaderFactory(
	private val library: LibraryRepository,
	private val dataRefreshService: DataRefreshService,
	private val clock: Clock = Clock.systemUTC(),
) {
	fun create(scope: CoroutineScope, load: suspend () -> Unit) = PageLoader(scope, library, dataRefreshService, clock, load)
}

/**
 * Keeps a page up to date. It runs [load] when the page is shown for the first time, and again when the page comes back or stays
 * on screen after something changed. At most one load runs at a time. [load] reports its own failures and must leave what is
 * already on screen in place, so a refresh never moves focus.
 *
 * Use it on the main thread.
 */
@OptIn(FlowPreview::class)
class PageLoader internal constructor(
	scope: CoroutineScope,
	library: LibraryRepository,
	private val dataRefreshService: DataRefreshService,
	private val clock: Clock,
	load: suspend () -> Unit,
) {
	private val requests = Channel<Unit>(Channel.CONFLATED)
	private var isVisible = false
	private var isDirty = false
	private var loadedAt: Instant? = null

	init {
		scope.launch {
			for (request in requests) {
				isDirty = false
				loadedAt = clock.instant()
				load()
			}
		}
		library.changes
			.onEach { isDirty = true }
			// A scan or a finished episode reports several changes in a row.
			.debounce(1.seconds)
			.onEach { if (isVisible) refreshIfNeeded() }
			.launchIn(scope)
	}

	fun onShow() {
		isVisible = true
		refreshIfNeeded()
	}

	fun onHide() {
		isVisible = false
	}

	/** Loads again no matter how old the data is. */
	fun reload() {
		requests.trySend(Unit)
	}

	/** Loads again the next time the page is shown. Call it from the load when part of it failed. */
	fun invalidate() {
		isDirty = true
	}

	private fun refreshIfNeeded() {
		if (isDirty || isOutdated()) requests.trySend(Unit)
	}

	private fun isOutdated(): Boolean {
		val since = loadedAt ?: return true
		val changes = with(dataRefreshService) { listOf(lastPlayback, lastMoviePlayback, lastTvPlayback, lastLibraryChange, lastFavoriteUpdate) }
		return since.until(clock.instant(), ChronoUnit.MINUTES) >= MaxAgeMinutes || changes.any { it != null && it > since }
	}

	private companion object {
		const val MaxAgeMinutes = 5L
	}
}
