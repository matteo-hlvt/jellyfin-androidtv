package app.crackflix.tv.item

import app.crackflix.tv.library.Failure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/**
 * The seasons on a series page. Episodes are loaded when their season is opened and stay after that. Every answer is kept under its
 * own season, so one that comes late does no harm.
 */
class ItemSeasons(private val store: ItemStore, private val repository: ItemPageRepository, private val scope: CoroutineScope) {
	private val jobs = HashMap<UUID, Job>()

	/** Seasons whose episodes may have changed since they were loaded. */
	private val outdated = HashSet<UUID>()

	/** The season the user opened, which stays open when the page is refreshed. */
	private var chosen: UUID? = null

	private val part get() = store.details.series

	/** Opens a tab. */
	fun open(id: String) {
		val season = id.toUUIDOrNull() ?: return
		if (part.seasons.orEmpty().none { it.id == season }) return
		chosen = season
		select(season)
		if (season !in part.episodes || season in outdated) load(season)
	}

	fun retry(id: String) {
		id.toUUIDOrNull()?.let(::load)
	}

	/** Whether the episodes are missing because the server no longer accepts the sign-in, so [retry] would not help. */
	fun isSignedOut(id: String): Boolean = (part.seasonsFailure ?: part.failures[id.toUUIDOrNull()]) == Failure.SignedOut

	/** Goes back to the season that is up next, such as after playback. */
	fun follow() {
		chosen = null
	}

	/** Begins with a season, for a page that was opened from one. */
	fun startAt(season: UUID) {
		if (chosen == null) chosen = season
	}

	/** Takes over which seasons there are, and waits for the episodes of the open one. */
	suspend fun refresh(seasons: List<BaseItemDto>) {
		val (specials, regular) = seasons.partition { it.isSpecials }
		val sorted = regular.sortedByDescending { it.indexNumber } + specials
		store.update { it.copy(series = it.series.copy(seasons = sorted, seasonsFailure = null)) }
		outdated += part.episodes.keys

		val ids = seasons.map { it.id }
		val next = part.next
		val season = chosen?.takeIf { it in ids }
			?: next?.seasonId?.takeIf { it in ids }
			?: next?.let { seasons.firstOrNull { season -> season.indexNumber == next.parentIndexNumber } }?.id
			?: part.firstSeason?.id
			?: return
		select(season)
		load(season).join()
	}

	private fun select(season: UUID) = store.update { it.copy(series = it.series.copy(selected = season)) }

	private fun load(season: UUID): Job {
		jobs[season]?.takeIf { it.isActive }?.let { return it }
		store.update { it.copy(series = it.series.copy(failures = it.series.failures - season)) }
		return scope.launch {
			val series = store.details.item?.id ?: return@launch
			try {
				val episodes = repository.episodes(series, season)
				outdated -= season
				store.update { it.copy(series = it.series.copy(episodes = it.series.episodes + (season to episodes))) }
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to load a season")
				// Episodes from before are better than a message.
				if (season !in part.episodes) {
					store.update { it.copy(series = it.series.copy(failures = it.series.failures + (season to Failure.of(error)))) }
				}
			}
		}.also { jobs[season] = it }
	}
}
