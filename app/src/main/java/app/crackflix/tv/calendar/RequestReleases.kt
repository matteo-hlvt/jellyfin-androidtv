package app.crackflix.tv.calendar

import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.DownloadProgress
import app.crackflix.tv.seerr.Episode
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.MovieDetails
import app.crackflix.tv.seerr.RequestFilter
import app.crackflix.tv.seerr.RequestStatus
import app.crackflix.tv.seerr.Season
import app.crackflix.tv.seerr.SeasonSummary
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SeriesDetails
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.text.MediaText
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration.Companion.minutes

/**
 * What the request server knows about [releases].
 *
 * @property next the first day after them on which something requested comes out.
 * @property isComplete whether all requests could be read.
 */
internal class RequestedReleases(
	val releases: List<Release> = emptyList(),
	val next: LocalDate? = null,
	val isComplete: Boolean = true,
)

/**
 * The open requests of the profile that is signed in, by the day their episodes and movies come out. Use it on the main thread.
 *
 * Dates hardly ever change, so they are remembered: loading again takes one call as long as nothing new was requested.
 */
internal class RequestReleases(
	private val server: RequestServer,
	private val access: QuietRequestAccess,
	private val mapper: RequestMapper,
	private val text: MediaText,
	private val clock: Clock,
) {
	/** What is known in one login, so nothing of it is left for the next profile. */
	private class Memory(val login: Long, val since: Instant) {
		var open: List<SeerrRequest>? = null
		val movies = HashMap<Int, MovieDetails>()
		val series = HashMap<Int, SeriesDetails>()
		val seasons = HashMap<Pair<Int, Int>, Season>()
	}

	private var memory: Memory? = null

	private val catalog get() = server.client!!.catalog
	private val login: Long? get() = (server.client?.state?.value as? SeerrState.ForProfile)?.generation

	/** Whether the profile was able to use the server when it was last asked. */
	val isConnected: Boolean get() = memory != null

	/** Emits when somebody else, or nobody, is signed in. */
	val logins: Flow<Long?> = server.client?.state?.map { (it as? SeerrState.ForProfile)?.generation }?.distinctUntilChanged() ?: emptyFlow()

	/** Emits when the profile requested something or took it back. */
	val changes: Flow<Unit> = server.changes.onEach { access.resume() }

	/** Asks the server again right away the next time, even if it did not answer just now. */
	fun retry() = access.resume()

	/** What comes out on [days]. Empty while the profile is not connected: the calendar does without requests then. */
	suspend fun load(days: Days): RequestedReleases {
		val isReady = access.isReady()
		val state = server.client?.state?.value as? SeerrState.ForProfile ?: return RequestedReleases()
		val login = state.generation
		if (!isReady) {
			// Once there were requests, their absence needs an explanation, unless the profile has disconnected itself.
			if (state is SeerrState.NotLinked && state.reason == null) memory = null
			if (memory?.login != login) return RequestedReleases()
		}
		val memory = memoryOf(login)

		val fresh = if (isReady) openRequests() else null
		if (fresh != null) memory.open = fresh
		val requests = memory.open.orEmpty().filter { it.title != null }.groupBy { it.title!! }
		val hasDetails = fresh != null && memory.loadDetails(requests, days)
		// The answers above may have come in after a switch of profiles.
		if (this.login != login) return RequestedReleases()

		return RequestedReleases(
			releases = requests.flatMap { (title, requests) -> memory.releases(title, requests) }.filter { it.date in days },
			next = requests.flatMap { (title, requests) -> memory.dates(title, requests) }.filter { it > days.last }.minOrNull(),
			isComplete = hasDetails,
		)
	}

	private fun memoryOf(login: Long): Memory {
		val now = clock.instant()
		memory?.takeIf { it.login == login && it.since + MaxAge > now }?.let { return it }
		// What is out of date still says that the profile was connected.
		return Memory(login, now).also { memory = it }
	}

	/** Null when they cannot be read. */
	private suspend fun openRequests(): List<SeerrRequest>? {
		val requests = mutableListOf<SeerrRequest>()
		for (page in 1..MaxPages) {
			when (val answer = server.client!!.requests.mine(RequestFilter.UNAVAILABLE, page)) {
				is SeerrResult.Failure -> {
					if (answer.failure.requestProblem == RequestProblem.Offline) access.pause()
					return null
				}

				is SeerrResult.Success -> {
					requests += answer.value.items
					if (!answer.value.hasNext) break
				}
			}
		}
		return requests
	}

	/**
	 * Reads what is not known yet about [requests], a few at a time.
	 *
	 * The server also fails for a title that TMDB has removed. That one is left out, as long as there is an answer for others.
	 *
	 * @return whether the server told everything it can.
	 */
	private suspend fun Memory.loadDetails(requests: Map<TitleKey, List<SeerrRequest>>, days: Days): Boolean = coroutineScope {
		val slots = Semaphore(ParallelCalls)
		val failures = requests.map { (title, requests) ->
			async { if (title.type == MediaType.MOVIE) listOf(loadMovie(title, slots)) else loadSeries(title, requests, days, slots) }
		}.awaitAll().flatten()
		failures.all { it == null || it.isAboutTitle } && (failures.isEmpty() || failures.any { it == null })
	}

	/** Returns what went wrong, if anything. */
	private suspend fun Memory.loadMovie(title: TitleKey, slots: Semaphore): SeerrFailure? =
		if (title.tmdbId in movies) null else slots.withPermit { catalog.movie(title.tmdbId) }.keep { movies[title.tmdbId] = it }

	/** Reads a series and those of its seasons that can be on [days]. Returns how each of them went, like [loadMovie]. */
	private suspend fun Memory.loadSeries(title: TitleKey, requests: List<SeerrRequest>, days: Days, slots: Semaphore): List<SeerrFailure?> {
		val id = title.tmdbId
		val failure = if (id in series) null else slots.withPermit { catalog.series(id) }.keep { series[id] = it }
		val details = series[id] ?: return listOf(failure)
		val missing = openSeasons(details, requests).filter { details.canAirOn(it, days) && (id to it.number) !in seasons }
		return missing.map { season -> slots.withPermit { catalog.season(id, season.number) }.keep { seasons[id to season.number] = it } } + null
	}

	private fun <T> SeerrResult<T>.keep(remember: (T) -> Unit): SeerrFailure? = when (this) {
		is SeerrResult.Success -> null.also { remember(value) }
		is SeerrResult.Failure -> failure
	}

	private val SeerrFailure.isAboutTitle get() = this is SeerrFailure.ServerError && code == TitleFailure

	/** The seasons that were asked for and are not complete yet. */
	private fun openSeasons(series: SeriesDetails, requests: List<SeerrRequest>): List<SeasonSummary> = series.seasons.filter { season ->
		requests.any { request ->
			val status = if (request.is4k) season.status4k else season.status
			status != DisplayStatus.AVAILABLE && request.seasons.any { it.number == season.number }
		}
	}

	/** Whether episodes of [season] can be on [days], as far as the dates of the seasons tell. */
	private fun SeriesDetails.canAirOn(season: SeasonSummary, days: Days): Boolean {
		val next = nextEpisode?.takeIf { it.season == season.number }?.airDate
		val start = listOfNotNull(season.airDate, next).minOrNull() ?: return false
		val following = seasons.filter { it.number > season.number }.mapNotNull { it.airDate }.minOrNull()
		return when {
			start > days.last -> false
			// Specials come out at any time.
			season.number == 0 -> true
			following != null -> following >= days.first
			else -> nextEpisode != null || lastAirDate == null || lastAirDate!! >= days.first
		}
	}

	private fun Memory.releases(title: TitleKey, requests: List<SeerrRequest>): List<Release> {
		val downloads = requests.flatMap { it.downloads }
		if (title.type == MediaType.MOVIE) return listOfNotNull(movies[title.tmdbId]?.let { release(it, downloads) })
		val series = series[title.tmdbId] ?: return emptyList()
		return openSeasons(series, requests).flatMap { season ->
			val isPending = requests.filter { request -> request.seasons.any { it.number == season.number } }
				.all { it.status == RequestStatus.PENDING }
			seasons[title.tmdbId to season.number]?.episodes.orEmpty()
				.mapNotNull { release(series, season.number, it, downloads, isPending) }
		}
	}

	/** Days on which something of [title] comes out, as far as they are known without looking into its seasons. */
	private fun Memory.dates(title: TitleKey, requests: List<SeerrRequest>): List<LocalDate> {
		if (title.type == MediaType.MOVIE) return listOfNotNull(movies[title.tmdbId]?.releaseDate)
		val series = series[title.tmdbId] ?: return emptyList()
		val open = openSeasons(series, requests)
		return open.mapNotNull { it.airDate } +
			listOfNotNull(series.nextEpisode?.takeIf { next -> open.any { it.number == next.season } }?.airDate) +
			open.flatMap { seasons[title.tmdbId to it.number]?.episodes.orEmpty() }.mapNotNull { it.airDate }
	}

	private fun release(movie: MovieDetails, downloads: List<DownloadProgress>): Release? {
		return Release(
			id = movie.key.cardId,
			kind = ReleaseKind.Movie,
			date = movie.releaseDate ?: return null,
			title = movie.title,
			subtitle = movie.runtimeMinutes?.takeIf { it > 0 }?.let { text.duration(it.minutes) },
			art = mapper.poster(movie.title, movie.posterPath),
			about = ReleaseDetails(mapper.facts(movie), mapper.scores(movie.voteAverage), overview = movie.overview?.ifBlank { null }),
			// The date is the one of the first release, which most often is in cinemas.
			isAwaited = true,
			download = downloads.firstOrNull()?.shown,
			request = movie.key,
			keys = setOf(ReleaseKey.movie(movie.key.tmdbId)),
		)
	}

	private fun release(
		series: SeriesDetails,
		season: Int,
		episode: Episode,
		downloads: List<DownloadProgress>,
		isPending: Boolean,
	): Release? {
		val number = episode.number ?: return null
		val code = text.episode(season, number)
		val length = series.episodeRuntimeMinutes?.takeIf { it > 0 }?.let { text.duration(it.minutes) }
		return Release(
			id = "${series.key.cardId}/$season/$number",
			kind = ReleaseKind.Show,
			date = episode.airDate ?: return null,
			title = series.title,
			subtitle = code,
			art = mapper.poster(series.title, series.posterPath),
			about = ReleaseDetails(
				facts = listOfNotNull(code, episode.name?.ifBlank { null }, length),
				scores = mapper.scores(episode.voteAverage).ifEmpty { mapper.scores(series.voteAverage) },
				overview = episode.overview?.ifBlank { null } ?: series.overview?.ifBlank { null },
			),
			isAwaited = isPending,
			// A season that arrives as a whole does not name its episodes.
			download = downloads.firstOrNull { it.season == season && it.episode == number }?.shown
				?: downloads.firstOrNull { it.season == season && it.episode == null }?.shown,
			request = series.key,
			keys = setOf(ReleaseKey.episode(series.key.tmdbId, season, number)),
		)
	}

	private val DownloadProgress.shown get() = ReleaseDownload(progress?.toFloat(), timeLeft?.takeIf { it.isPositive() })

	private companion object {
		/** The server lists 20 requests on a page. Every title on them takes a call the first time. */
		const val MaxPages = 2
		const val ParallelCalls = 4

		/** What the server answers for a title it finds nothing about. */
		const val TitleFailure = 500
		val MaxAge: Duration = Duration.ofHours(6)
	}
}
