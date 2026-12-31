package app.crackflix.tv.seerr

import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration

enum class MediaType(internal val wire: String) {
	MOVIE("movie"),
	SERIES("tv"),
}

/** TMDB numbers movies and series separately, so an id means nothing without its type. */
data class TitleKey(val type: MediaType, val tmdbId: Int)

/** The one status shown for a title or a season. */
enum class DisplayStatus {
	/** Seerr gave no usable answer. Never offer a request on it. */
	UNKNOWN,
	NOT_IN_LIBRARY,
	REQUESTED,
	APPROVED,
	DOWNLOADING,
	PARTIALLY_AVAILABLE,
	AVAILABLE,

	/** The active account's own request was declined. It may ask again. */
	DECLINED,
	FAILED,
	;

	/**
	 * Whether asking for the movie or season makes sense. Permission and quota are another question. For a series as a whole this says
	 * only that nothing of it was requested yet: use [SeriesDetails.requestableSeasons].
	 */
	val isRequestable: Boolean get() = this == NOT_IN_LIBRARY || this == DECLINED
}

/**
 * A title in a list.
 *
 * @property status Lists do not contain requests, so a declined request shows as [DisplayStatus.NOT_IN_LIBRARY] until the
 * details are read.
 * @property blocklisted Seerr refuses requests for it. [status] is unknown then.
 */
data class SeerrTitle(
	val key: TitleKey,
	val title: String,
	val year: Int?,
	val date: LocalDate?,
	val posterPath: String?,
	val backdropPath: String?,
	val voteAverage: Double?,
	val voteCount: Int?,
	val overview: String?,
	val genreIds: List<Int>,
	val originalLanguage: String?,
	val status: DisplayStatus,
	val status4k: DisplayStatus,
	val blocklisted: Boolean,
)

/** @property page Counted from 1. */
data class Page<out T>(val items: List<T>, val page: Int, val totalPages: Int, val totalResults: Int) {
	val hasNext: Boolean get() = page < totalPages
}

sealed interface SearchResult {
	data class Title(val title: SeerrTitle) : SearchResult
	data class Person(val person: PersonSummary) : SearchResult
}

data class PersonSummary(val tmdbId: Int, val name: String, val profilePath: String?, val knownFor: List<SeerrTitle>)

data class Genre(val id: Int, val name: String)

/**
 * What the library and the download clients know about one title.
 *
 * @property ownRequests Requests of the verified account, newest first.
 * @property addedAt When it arrived. Null as long as nothing of it is there.
 * @property requestedByOthers Somebody else has an active request. Who that is stays out of this library on purpose.
 * @property jellyfinItemId The item in Jellyfin's library that Seerr takes for this title. Compare it with the title before playing it.
 */
data class LibraryState(
	val status: DisplayStatus,
	val status4k: DisplayStatus,
	val blocklisted: Boolean,
	val downloads: List<DownloadProgress>,
	val downloads4k: List<DownloadProgress>,
	val ownRequests: List<SeerrRequest>,
	val requestedByOthers: Boolean,
	val addedAt: Instant?,
	val jellyfinItemId: String? = null,
)

/**
 * One file on its way.
 *
 * @property id of the download it is part of. All episodes of a season pack have the same one.
 * @property sizeBytes of the whole download.
 * @property progress Between 0 and 1.
 */
data class DownloadProgress(
	val id: String?,
	val title: String?,
	val status: String?,
	val sizeBytes: Long?,
	val sizeLeftBytes: Long?,
	val progress: Double?,
	val timeLeft: Duration?,
	val estimatedCompletion: Instant?,
	val season: Int?,
	val episode: Int?,
)

/** @property progress Between 0 and 1. */
data class DownloadTotal(val sizeBytes: Long, val progress: Double)

/** All downloads together, each of them counted once however many episodes it brings. Null while no size is known. */
fun List<DownloadProgress>.total(): DownloadTotal? {
	val sized = filter { it.sizeBytes != null && it.sizeLeftBytes != null }.distinctBy { it.id ?: it }
	val size = sized.sumOf { it.sizeBytes ?: 0 }
	val left = sized.sumOf { it.sizeLeftBytes ?: 0 }
	return if (size > 0) DownloadTotal(size, (1 - left / size.toDouble()).coerceIn(0.0, 1.0)) else null
}

data class MovieDetails(
	val key: TitleKey,
	val title: String,
	val originalTitle: String?,
	val tagline: String?,
	val overview: String?,
	val releaseDate: LocalDate?,
	val certification: Certification?,
	val runtimeMinutes: Int?,
	val genres: List<Genre>,
	val voteAverage: Double?,
	val voteCount: Int?,
	val status: String?,
	val originalLanguage: String?,
	val budget: Long?,
	val revenue: Long?,
	val studios: List<Company>,
	val trailer: Trailer?,
	val cast: List<CastMember>,
	val crew: List<CrewMember>,
	val collection: CollectionSummary?,
	val keywords: List<String>,
	val posterPath: String?,
	val backdropPath: String?,
	val imdbId: String?,
	val library: LibraryState,
)

data class SeriesDetails(
	val key: TitleKey,
	val title: String,
	val originalTitle: String?,
	val tagline: String?,
	val overview: String?,
	val firstAirDate: LocalDate?,
	val lastAirDate: LocalDate?,
	val certification: Certification?,
	val episodeRuntimeMinutes: Int?,
	val genres: List<Genre>,
	val voteAverage: Double?,
	val voteCount: Int?,
	val status: String?,
	val inProduction: Boolean?,
	val originalLanguage: String?,
	val numberOfSeasons: Int?,
	val numberOfEpisodes: Int?,
	val networks: List<Company>,
	val studios: List<Company>,
	val nextEpisode: Episode?,
	val trailer: Trailer?,
	val cast: List<CastMember>,
	val crew: List<CrewMember>,
	val keywords: List<String>,
	val posterPath: String?,
	val backdropPath: String?,
	val imdbId: String?,
	val seasons: List<SeasonSummary>,
	val library: LibraryState,
) {
	/**
	 * What can still be requested, also when the rest of the series is there already. Seasons without episodes are left out. Specials
	 * are in it, but Seerr takes them only with [SeerrSettings.specialsEnabled].
	 */
	fun requestableSeasons(is4k: Boolean = false): List<SeasonSummary> =
		seasons.filter { (if (is4k) it.status4k else it.status).isRequestable && it.episodeCount != 0 }
}

/** @property country The country the rating is from: the viewer's, or US if theirs has none. */
data class Certification(val rating: String, val country: String)

data class Company(val id: Int?, val name: String, val logoPath: String?)

data class Trailer(val youtubeKey: String, val name: String?)

data class CastMember(val personId: Int, val name: String, val character: String?, val profilePath: String?)

data class CrewMember(val personId: Int, val name: String, val job: String?, val department: String?, val profilePath: String?)

data class CollectionSummary(val id: Int, val name: String, val posterPath: String?, val backdropPath: String?)

/** @property number 0 is the season of specials. */
data class SeasonSummary(
	val number: Int,
	val name: String?,
	val overview: String?,
	val episodeCount: Int?,
	val airDate: LocalDate?,
	val posterPath: String?,
	val status: DisplayStatus,
	val status4k: DisplayStatus,
)

data class Season(
	val number: Int,
	val name: String?,
	val overview: String?,
	val airDate: LocalDate?,
	val posterPath: String?,
	val episodes: List<Episode>,
)

data class Episode(
	val season: Int?,
	val number: Int?,
	val name: String?,
	val overview: String?,
	val airDate: LocalDate?,
	val stillPath: String?,
	val voteAverage: Double?,
)

/** Ratings of other sites. A property is null when Seerr found none. */
data class ExternalRatings(val rottenTomatoes: RottenTomatoesRating?, val imdb: ImdbRating?)

/** Scores in percent, with Rotten Tomatoes' own words such as "Certified Fresh". */
data class RottenTomatoesRating(
	val criticsScore: Int?,
	val criticsRating: String?,
	val audienceScore: Int?,
	val audienceRating: String?,
	val url: String?,
)

/** @property score From 0 to 10. */
data class ImdbRating(val score: Double, val votes: Int?, val url: String?)

data class PersonDetails(
	val tmdbId: Int,
	val name: String,
	val knownFor: String?,
	val birthday: LocalDate?,
	val deathday: LocalDate?,
	val placeOfBirth: String?,
	val biography: String?,
	val profilePath: String?,
	val cast: List<Credit>,
	val crew: List<Credit>,
)

/** @property role The character for cast, the job for crew. */
data class Credit(val title: SeerrTitle, val role: String?, val episodeCount: Int?)
