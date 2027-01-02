package app.crackflix.tv.calendar

import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.ui.calendar.ReleaseStatus
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MetaChip
import org.jellyfin.sdk.model.api.BaseItemDto
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import kotlin.time.Duration

/**
 * A movie or episode on the day it comes out, in the time zone of the television.
 *
 * @property id stays the same when the calendar is loaded again.
 * @property time when it airs, if anybody knows.
 * @property dueAt from this moment on it should be there. A day without a time has to pass first.
 * @property isAwaited whether nobody can expect it at [dueAt]: its request waits for approval, or it only opens in cinemas then.
 * @property isHere whether the library has a file of it.
 * @property item what the library knows about it. The library can also list episodes it does not have.
 * @property request the title the profile asked for, if this is part of a request.
 * @property keys how the library and the request server recognize it as the same release. Two for a double episode, none if the library
 * does not say.
 */
internal data class Release(
	val id: String,
	val kind: ReleaseKind,
	val date: LocalDate,
	val title: String,
	val time: LocalTime? = null,
	val dueAt: LocalDateTime = date.plusDays(1).atStartOfDay(),
	val subtitle: String? = null,
	val art: Art = Art(seed = title),
	val about: ReleaseDetails = ReleaseDetails(),
	val isAwaited: Boolean = false,
	val isHere: Boolean = false,
	val download: ReleaseDownload? = null,
	val item: BaseItemDto? = null,
	val request: TitleKey? = null,
	val keys: Set<ReleaseKey> = emptySet(),
) {
	fun statusAt(now: LocalDateTime): ReleaseStatus = when {
		isHere -> ReleaseStatus.Available
		download != null -> if (download.isComplete) ReleaseStatus.Downloaded else ReleaseStatus.Downloading
		now < dueAt -> ReleaseStatus.Scheduled
		isAwaited -> ReleaseStatus.Requested
		else -> ReleaseStatus.Missing
	}
}

internal enum class ReleaseKind { Show, Movie }

internal data class ReleaseKey(val title: TitleKey, val season: Int? = null, val episode: Int? = null) {
	companion object {
		fun movie(tmdbId: Int) = ReleaseKey(TitleKey(MediaType.MOVIE, tmdbId))
		fun episode(seriesId: Int, season: Int, episode: Int) = ReleaseKey(TitleKey(MediaType.SERIES, seriesId), season, episode)
	}
}

/** @property progress 0 to 1. */
internal data class ReleaseDownload(val progress: Float? = null, val timeLeft: Duration? = null) {
	/** Everything has arrived, but the library does not have it yet. */
	val isComplete: Boolean get() = progress != null && progress >= 1f
}

/** What the pill says about a release beside its title and state. */
internal data class ReleaseDetails(
	val facts: List<String> = emptyList(),
	val scores: List<MetaChip> = emptyList(),
	val formats: List<MetaChip> = emptyList(),
	val overview: String? = null,
) {
	/** Fills the gaps with what [other] knows. */
	fun or(other: ReleaseDetails) = ReleaseDetails(
		facts = facts.ifEmpty { other.facts },
		scores = scores.ifEmpty { other.scores },
		formats = formats.ifEmpty { other.formats },
		overview = overview ?: other.overview,
	)
}

/**
 * Every release once, in the order of the days. Where both know a release, the library says whether it is there and when it came out, and
 * the request server whether it is on its way.
 */
internal fun mergeReleases(library: List<Release>, requested: List<Release>): List<Release> {
	val own = library.withoutCopies()
	val known = own.flatMap { release -> release.keys.map { it to release.id } }.toMap()
	val matches = requested.groupBy { release -> release.keys.firstNotNullOfOrNull(known::get) }
	val merged = own.map { release ->
		val same = matches[release.id] ?: return@map release
		release.copy(
			download = same.firstNotNullOfOrNull { it.download },
			request = same.first().request,
			about = release.about.or(same.first().about),
		)
	}
	return (merged + matches[null].orEmpty()).sortedWith(ReleaseOrder)
}

/** The library can have a movie twice, or still list an episode as missing that has arrived. */
private fun List<Release>.withoutCopies(): List<Release> {
	val seen = HashSet<ReleaseKey>()
	val kept = sortedByDescending { it.isHere }.filter { it.keys.isEmpty() || it.keys.count(seen::add) > 0 }.mapTo(HashSet()) { it.id }
	return filter { it.id in kept }.distinctBy { it.id }
}

/** Within a day what has a time comes first, and the episodes of a series stay together. */
private val ReleaseOrder: Comparator<Release> =
	compareBy<Release>({ it.date }, { it.time ?: LocalTime.MAX }, { it.kind }, { it.title }, { it.subtitle })

/**
 * The release that stands for today: the next one that is still to come, otherwise the last one. Those with a time go first, since
 * nobody knows when the others come.
 */
internal fun List<Release>.announcedAt(now: LocalDateTime): Release? {
	val today = filter { it.date == now.toLocalDate() }
	return today.filter { it.time != null && it.time > now.toLocalTime() }.minByOrNull { it.time!! }
		?: today.firstOrNull { it.time == null && !it.isHere }
		?: today.filter { it.time != null }.maxByOrNull { it.time!! }
		?: today.lastOrNull()
}
