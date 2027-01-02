package app.crackflix.tv.calendar

import app.crackflix.tv.library.Failure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration.Companion.seconds

/**
 * What is known about some [days].
 *
 * @property next the day of the first release after them. Only looked up when nothing comes out on the days themselves.
 * @property gap what could not be loaded and never was before.
 * @property loadedAt how old the oldest part of it is.
 * @property version tells whether something has changed since it was loaded.
 */
internal data class Period(
	val days: Days,
	val library: List<Release> = emptyList(),
	val requested: List<Release> = emptyList(),
	val next: LocalDate? = null,
	val gap: Gap? = null,
	val loadedAt: Instant,
	val version: Int,
) {
	val releases: List<Release> by lazy { mergeReleases(library, requested).filter { it.date in days } }
}

internal enum class Gap { Requests, Library }

/**
 * Loads weeks and months and remembers the last ones. Use it on the main thread.
 *
 * @param onChange called whenever something new is known, while the rest may still be on its way.
 */
internal class Periods(
	private val library: LibraryReleases,
	private val requests: RequestReleases,
	private val clock: Clock,
	private val onChange: () -> Unit,
) {
	private val known = ArrayDeque<Period>()
	private var version = 0

	/** The latest that is known about all of [days]. */
	fun find(days: Days): Period? = known.lastOrNull { days in it.days }

	/** Whether there is nothing to gain from loading [days] again. */
	fun isFresh(days: Days): Boolean {
		val period = find(days) ?: return false
		// What follows an empty week was only looked up if the period itself was empty.
		val isComplete = period.days == days || period.releases.any { it.date in days } || nextAfter(days) != null
		return isComplete && period.version == version && period.loadedAt + MaxAge > clock.instant()
	}

	/** The day of the first release after [days], if it is known. */
	fun nextAfter(days: Days): LocalDate? {
		val period = find(days) ?: return null
		return period.releases.firstOrNull { it.date > days.last }?.date ?: period.next
	}

	/** Something has changed on the server. What is known remains until it is loaded again. */
	fun expire() {
		version++
	}

	fun clear() = known.clear()

	/** Starts over with [days]. */
	fun forget(days: Days) {
		known.removeAll { days in it.days }
	}

	/**
	 * Loads [days]. The library comes first, requests are added as soon as they are there.
	 *
	 * @return what went wrong with the library. What was known before remains then.
	 */
	suspend fun load(days: Days): Failure? = coroutineScope {
		val version = version
		val requested = async { requests.load(days) }
		val own = try {
			library.load(days)
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to load the calendar")
			loadWithoutLibrary(days, requested)
			return@coroutineScope Failure.of(error)
		}

		val before = find(days)
		val period = Period(
			days = days,
			library = own,
			requested = before?.requested.orEmpty(),
			gap = before?.gap.takeIf { it == Gap.Requests },
			loadedAt = clock.instant(),
			// Whoever leaves before the requests are there has to get them the next time.
			version = Outdated,
		)
		val next = if (period.releases.isEmpty()) nextInLibrary(days) else null
		// An empty page would only be true for a moment, but nobody should have to wait for a server that does not answer.
		if (period.releases.isNotEmpty() || !requested.isSoonDone()) remember(period.copy(next = next?.await()))

		val answer = requested.await()
		val complete = period.with(answer).copy(version = if (answer.isComplete) version else Outdated)
		remember(if (complete.releases.isEmpty()) complete.copy(next = listOfNotNull(next?.await(), answer.next).minOrNull()) else complete)
		next?.cancel()
		null
	}

	/** Keeps what is known of the library. A page that has nothing of it is worth showing only if there are requests on it. */
	private suspend fun loadWithoutLibrary(days: Days, requested: Deferred<RequestedReleases>) {
		val before = find(days)
		val period = before?.copy(days = days, version = Outdated)
			?: Period(days, gap = Gap.Library, loadedAt = clock.instant(), version = Outdated)
		if (period.releases.isNotEmpty()) {
			remember(period)
		} else if (!requested.isSoonDone()) {
			return requested.cancel()
		}
		val complete = period.with(requested.await())
		if (complete.releases.isNotEmpty()) remember(complete)
	}

	private suspend fun Deferred<*>.isSoonDone() = withTimeoutOrNull(Patience) { join() } != null

	/**
	 * Asks again how far the downloads on [days] are.
	 *
	 * @return false when one of them has ended, so the library may have it by now.
	 */
	suspend fun updateDownloads(days: Days): Boolean {
		val answer = requests.load(days)
		val period = find(days) ?: return true
		if (!answer.isComplete) return true
		val running = answer.releases.filter { it.download != null }.mapTo(HashSet()) { it.id }
		if (period.requested.any { it.download != null && it.date in days && it.id !in running }) return false
		val others = period.requested.filter { it.date !in days }
		known[known.lastIndexOf(period)] = period.copy(requested = others + answer.releases)
		onChange()
		return true
	}

	/** Requests that could not be read are those from before, as far as there are any. */
	private fun Period.with(answer: RequestedReleases): Period {
		if (answer.isComplete) return copy(requested = answer.releases, gap = gap.takeIf { it == Gap.Library })
		val fresh = answer.releases.mapTo(HashSet()) { it.id }
		return copy(requested = answer.releases + requested.filter { it.id !in fresh }, gap = gap ?: Gap.Requests)
	}

	private fun CoroutineScope.nextInLibrary(days: Days) = async {
		try {
			library.next(days.last)
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to find the next release")
			null
		}
	}

	private fun remember(period: Period) {
		known.removeAll { it.days in period.days }
		known += period
		if (known.size > MaxKnown) known.removeFirst()
		onChange()
	}

	private companion object {
		val MaxAge: Duration = Duration.ofMinutes(5)
		val Patience = 5.seconds
		const val MaxKnown = 8

		/** The version of something that has to be loaded again anyway. */
		const val Outdated = -1
	}
}
