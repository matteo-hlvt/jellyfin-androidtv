package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.ui.seerr.detail.SeerrTitleProblem
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber
import kotlin.time.Duration.Companion.seconds

/**
 * Loads the page of a title into its [store]: the details first, then everything else, each part on its own.
 *
 * @param profileName name of the profile that is signed in.
 * @param onNoAccess Called when this profile cannot use the server.
 */
@Suppress("LongParameterList")
internal class TitleLoader(
	private val key: TitleKey,
	private val store: TitleStore,
	private val server: RequestServer,
	private val library: PlayableTitles,
	private val progress: RequestProgressMapper,
	private val profileName: () -> String,
	private val hasTrailer: (youtubeKey: String) -> Boolean,
	private val onNoAccess: () -> Unit,
) {
	/** One rereading of the details at a time, or an older answer could arrive last. */
	private val reading = Mutex()
	private var similar = similar()
	private var recommendations = recommendations()

	/** Whether everything the last load asked for has arrived. */
	var isComplete = true
		private set

	/** Forgets what was loaded for another login. */
	fun clear() {
		store.clear()
		similar = similar()
		recommendations = recommendations()
	}

	suspend fun load() = coroutineScope {
		isComplete = true
		val isReady = server.isReady()
		val client = server.client
		val state = client?.state?.value
		// While nobody is signed in there is nobody to explain anything to. The page loads again for whoever comes.
		if (state == SeerrState.NoProfile) return@coroutineScope
		if (!isReady || state !is SeerrState.Linked) {
			// A lost connection is no reason to take away what is there.
			if (state is SeerrState.Unavailable && store.data.value.isShown) onFailure(SeerrFailure.Access(state.problem)) else onNoAccess()
			return@coroutineScope
		}
		val viewer = Viewer(state.generation, state.profile, profileName(), state.account)
		store.begin(viewer) { it.copy(settings = state.settings) }

		val quota = launch { loadQuota() }
		if (!readDetails(client, viewer.generation)) return@coroutineScope
		launch { loadRatings(client, viewer.generation) }
		launch { loadSimilar(viewer.generation) }
		launch { loadRecommendations(viewer.generation) }
		launch { loadRequestedQuality(client, viewer.generation) }
		val playable = launch { findPlayable(viewer.generation) }
		if (!store.data.value.isShown) {
			// Both answer quickly and decide which buttons there are. Focus should not start on one that is replaced a moment later.
			withTimeoutOrNull(Patience) { listOfNotNull(quota, playable.takeIf { store.data.value.status.isInLibrary }).joinAll() }
			store.update(viewer.generation) { it.copy(isShown = true) }
		}
	}

	/** Reads the details again without a trace of it on screen, and what depends on them. */
	suspend fun refresh() {
		val client = server.client ?: return
		val generation = store.data.value.viewer?.generation ?: return
		val before = store.data.value.library?.status
		if (readDetails(client, generation) && before != store.data.value.library?.status) findPlayable(generation)
	}

	/** @return Whether the details are up to date now. */
	private suspend fun readDetails(client: SeerrClient, generation: Long): Boolean = reading.withLock {
		var revision: Int
		var result: SeerrResult<TitleDetails>
		do {
			revision = store.revision
			result = client.catalog.run {
				when (key.type) {
					MediaType.MOVIE -> when (val movie = movie(key.tmdbId)) {
						is SeerrResult.Success -> SeerrResult.Success(TitleDetails.Movie(movie.value))
						is SeerrResult.Failure -> movie
					}

					MediaType.SERIES -> when (val series = series(key.tmdbId)) {
						is SeerrResult.Success -> SeerrResult.Success(TitleDetails.Series(series.value))
						is SeerrResult.Failure -> series
					}
				}
			}
		} while (revision != store.revision && result is SeerrResult.Success)
		when (val read = result) {
			is SeerrResult.Success -> {
				val trailer = read.value.trailer
				val linked = client.state.value as? SeerrState.Linked
				store.update(generation) {
					it.copy(
						details = read.value,
						problem = null,
						hasTrailer = trailer != null && hasTrailer(trailer.youtubeKey),
						// The client reads these again before it sends anything.
						settings = linked?.settings ?: it.settings,
						viewer = it.viewer?.run { copy(account = linked?.account?.takeIf { now -> now.id == account.id } ?: account) },
					)
				}
				generation == server.generation
			}

			is SeerrResult.Failure -> {
				if (generation == server.generation) onFailure(read.failure)
				false
			}
		}
	}

	private fun onFailure(failure: SeerrFailure) {
		isComplete = false
		if (failure == SeerrFailure.ProfileChanged) return
		val problem = when (failure.requestProblem) {
			RequestProblem.NoAccess -> return onNoAccess()
			RequestProblem.Offline -> SeerrTitleProblem.Offline
			RequestProblem.Missing -> SeerrTitleProblem.Missing
			RequestProblem.Failed -> SeerrTitleProblem.Failed
		}
		val data = store.data.value
		if (data.isShown && problem != SeerrTitleProblem.Missing) return
		data.viewer?.let { viewer -> store.update(viewer.generation) { it.copy(problem = problem) } }
	}

	/** Reads what is left of the limits of the account. The page works without. */
	suspend fun loadQuota() {
		val generation = store.data.value.viewer?.generation ?: return
		val quotas = part { server.client?.requests?.quotas() } ?: return
		store.update(generation) { it.copy(quota = quotas.of(key.type)) }
	}

	private suspend fun loadRatings(client: SeerrClient, generation: Long) {
		if (store.data.value.ratings != null) return
		val ratings = part { client.catalog.ratings(key) } ?: return
		store.update(generation) { it.copy(ratings = ratings) }
	}

	/** A row that could not be loaded is not there, unless it was before. */
	private suspend fun loadSimilar(generation: Long) {
		val titles = part { similar.load() }
		store.update(generation) { it.copy(similar = titles ?: it.similar.orEmpty()) }
	}

	private suspend fun loadRecommendations(generation: Long) {
		val titles = part { recommendations.load() }
		store.update(generation) { it.copy(recommendations = titles ?: it.recommendations.orEmpty()) }
	}

	/** Reads on in one of the rows. */
	suspend fun loadMore(row: String) {
		val generation = store.data.value.viewer?.generation ?: return
		when (row) {
			TitleRow.Similar -> similar.more()?.let { titles -> store.update(generation) { it.copy(similar = titles) } }
			TitleRow.Recommendations -> recommendations.more()?.let { titles -> store.update(generation) { it.copy(recommendations = titles) } }
		}
	}

	/** Seerr only names the quality profile to those who may choose it. */
	private suspend fun loadRequestedQuality(client: SeerrClient, generation: Long) {
		val data = store.data.value
		val request = progress.own(data)?.takeIf { it.profileName == null } ?: return
		val profile = request.profileId ?: return
		val service = request.serverId ?: return
		if (data.requestedQuality != null || data.viewer?.account?.permissions?.mayChooseService != true) return
		val name = part { client.requests.serviceDetails(key.type, service) }?.profiles?.firstOrNull { it.id == profile }?.name
		store.update(generation) { it.copy(requestedQuality = name) }
	}

	private suspend fun findPlayable(generation: Long) {
		val details = store.data.value.details ?: return
		try {
			val playable = library.find(details)
			store.update(generation) { it.copy(playable = playable) }
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to look for a title in the library")
			isComplete = false
		}
	}

	private suspend fun <T> part(read: suspend () -> SeerrResult<T>?): T? {
		val result = read()
		if (result is SeerrResult.Failure) isComplete = false
		return result?.getOrNull()
	}

	private fun similar() = RelatedTitles(key) { server.client?.catalog?.similar(key, it) ?: Nowhere }
	private fun recommendations() = RelatedTitles(key) { server.client?.catalog?.recommendations(key, it) ?: Nowhere }

	private companion object {
		val Patience = 1.seconds
		val Nowhere = SeerrResult.Failure(SeerrFailure.NotLinked)
	}
}
