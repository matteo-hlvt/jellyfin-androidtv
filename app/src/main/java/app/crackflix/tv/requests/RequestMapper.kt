package app.crackflix.tv.requests

import app.crackflix.tv.navigation.Route
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.CastMember
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.ExternalRatings
import app.crackflix.tv.seerr.Genre
import app.crackflix.tv.seerr.MovieDetails
import app.crackflix.tv.seerr.PersonSummary
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.SeriesDetails
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.TmdbImages
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RequestStatus
import kotlin.time.Duration.Companion.minutes
import app.crackflix.tv.seerr.MediaType as SeerrMediaType

/** Turns what the request server knows about titles and people into cards and facts. Leaves out whatever it does not know. */
internal class RequestMapper(private val text: MediaText) {
	/** A portrait card. Its pill says what a list knows, which is less than [pill] says once the details are loaded. */
	fun card(title: SeerrTitle): MediaCard = MediaCard(
		id = title.key.cardId,
		title = title.title,
		meta = title.year?.toString(),
		art = poster(title.title, title.posterPath),
		type = title.key.type.shown,
		status = title.status.shown,
		reflection = Reflection(
			id = title.key.cardId,
			title = title.title,
			facts = listOfNotNull(title.year?.toString()),
			chips = scores(title.voteAverage) + MetaChip.Status(title.status.shown),
			overview = title.overview,
			art = poster(title.title, title.posterPath),
		),
	)

	fun card(person: PersonSummary) = MediaCard(personCardId(person.tmdbId), person.name, art = portrait(person.name, person.profilePath))

	fun card(member: CastMember) = MediaCard(
		id = personCardId(member.personId),
		title = member.name,
		meta = member.character?.ifBlank { null },
		art = portrait(member.name, member.profilePath),
	)

	fun pill(movie: MovieDetails, ratings: ExternalRatings? = null) = Reflection(
		id = movie.key.cardId,
		title = movie.title,
		facts = facts(movie),
		chips = scores(movie.voteAverage, ratings) + MetaChip.Status(movie.library.status.shown),
		overview = movie.overview,
		art = poster(movie.title, movie.posterPath),
	)

	fun pill(series: SeriesDetails, ratings: ExternalRatings? = null) = Reflection(
		id = series.key.cardId,
		title = series.title,
		facts = facts(series),
		chips = scores(series.voteAverage, ratings) + MetaChip.Status(series.library.status.shown),
		overview = series.overview,
		art = poster(series.title, series.posterPath),
	)

	/** "2024", "PG-13", "1h 58m", "Drama · Crime" */
	fun facts(movie: MovieDetails): List<String> = listOfNotNull(
		movie.releaseDate?.year?.toString(),
		movie.certification?.rating,
		movie.runtimeMinutes?.takeIf { it > 0 }?.let { text.duration(it.minutes) },
		genres(movie.genres),
	)

	/** "2019–2026", "TV-14", "4 seasons", "Drama · Crime" */
	fun facts(series: SeriesDetails): List<String> = listOfNotNull(
		years(series),
		series.certification?.rating,
		series.numberOfSeasons?.takeIf { it > 0 }?.let(text::seasons),
		genres(series.genres),
	)

	/** Ratings of IMDb and of critics, as far as they are known, and that of TMDB. */
	fun scores(voteAverage: Double?, ratings: ExternalRatings? = null): List<MetaChip> = listOfNotNull(
		ratings?.imdb?.score?.takeIf { it > 0 }?.let { MetaChip.Stars(text.score(it.toFloat())) },
		ratings?.rottenTomatoes?.criticsScore?.let { MetaChip.Critics(text.percent(it.toFloat())) },
		voteAverage?.takeIf { it > 0 }?.let { MetaChip.Tmdb(text.percent((it * PercentPerPoint).toFloat())) },
	)

	fun poster(title: String, path: String?) = Art(TmdbImages.poster(path), seed = title)

	/** Null without a picture, because the page has a background of its own. */
	fun backdrop(title: String, path: String?): Art? = TmdbImages.backdrop(path)?.let { Art(it, seed = title) }

	fun portrait(name: String, path: String?) = Art(TmdbImages.portrait(path), seed = name)

	private fun years(series: SeriesDetails): String? {
		val start = series.firstAirDate?.year ?: return null
		val end = series.lastAirDate?.year?.takeIf { it > start }
		return when {
			series.inProduction == true -> "$start–"
			end != null -> "$start–$end"
			else -> start.toString()
		}
	}

	private fun genres(genres: List<Genre>): String? = genres.take(2).joinToString(" · ") { it.name }.ifEmpty { null }

	private companion object {
		const val PercentPerPoint = 10
	}
}

val SeerrMediaType.shown: MediaType
	get() = when (this) {
		SeerrMediaType.MOVIE -> MediaType.Movie
		SeerrMediaType.SERIES -> MediaType.Series
	}

val DisplayStatus.shown: RequestStatus
	get() = when (this) {
		DisplayStatus.UNKNOWN -> RequestStatus.Unknown
		DisplayStatus.NOT_IN_LIBRARY -> RequestStatus.NotInLibrary
		DisplayStatus.REQUESTED -> RequestStatus.Requested
		DisplayStatus.APPROVED -> RequestStatus.Approved
		DisplayStatus.DOWNLOADING -> RequestStatus.Downloading
		DisplayStatus.PARTIALLY_AVAILABLE -> RequestStatus.PartiallyAvailable
		DisplayStatus.AVAILABLE -> RequestStatus.Available
		DisplayStatus.DECLINED -> RequestStatus.Declined
		DisplayStatus.FAILED -> RequestStatus.Failed
	}

private const val MoviePrefix = "movie/"
private const val SeriesPrefix = "tv/"
private const val PersonPrefix = "person/"

/** Id of the card of a title. Movies and series are numbered separately, so the type is part of it. */
val TitleKey.cardId: String get() = (if (type == SeerrMediaType.MOVIE) MoviePrefix else SeriesPrefix) + tmdbId

val TitleKey.route: Route.SeerrTitle get() = Route.SeerrTitle(isMovie = type == SeerrMediaType.MOVIE, tmdbId)

fun personCardId(tmdbId: Int): String = PersonPrefix + tmdbId

/** The page behind a card this mapper made, or null for any other card. */
fun requestRouteOf(cardId: String): Route? {
	val number = cardId.substringAfter('/').toIntOrNull() ?: return null
	return when (cardId.substringBefore('/') + "/") {
		MoviePrefix -> Route.SeerrTitle(isMovie = true, number)
		SeriesPrefix -> Route.SeerrTitle(isMovie = false, number)
		PersonPrefix -> Route.SeerrPerson(number)
		else -> null
	}
}

/** What a page can do about a call to the request server that failed. */
enum class RequestProblem {
	/** Try again later, or on another network. */
	Offline,

	/** There is no such title or person any more. */
	Missing,

	/** The profile cannot use the server right now. The section says why and what to do. */
	NoAccess,

	/** The server answered with something unusable. */
	Failed,
}

/** Not called "problem", because [SeerrFailure.Access] has something else by that name. */
val SeerrFailure.requestProblem: RequestProblem
	get() = when (this) {
		is SeerrFailure.Access -> when (problem) {
			is AccessProblem.Unreachable, is AccessProblem.Down -> RequestProblem.Offline
			else -> RequestProblem.NoAccess
		}

		SeerrFailure.NotFound -> RequestProblem.Missing
		SeerrFailure.ProfileChanged, SeerrFailure.NotLinked, SeerrFailure.SessionExpired, SeerrFailure.IdentityMismatch ->
			RequestProblem.NoAccess

		SeerrFailure.PermissionDenied, is SeerrFailure.ServerError, SeerrFailure.UnexpectedAnswer -> RequestProblem.Failed
	}
