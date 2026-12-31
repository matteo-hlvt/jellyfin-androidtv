package app.crackflix.tv.requests.title

import app.crackflix.tv.seerr.CastMember
import app.crackflix.tv.seerr.CrewMember
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.LibraryState
import app.crackflix.tv.seerr.MovieDetails
import app.crackflix.tv.seerr.RequestStatus
import app.crackflix.tv.seerr.SeasonSummary
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.seerr.SeriesDetails
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.Trailer

/** What movies and series have in common on their page. */
internal sealed interface TitleDetails {
	val key: TitleKey
	val title: String
	val originalTitle: String?
	val trailer: Trailer?
	val cast: List<CastMember>
	val crew: List<CrewMember>
	val library: LibraryState

	/** Empty for a movie. */
	val seasons: List<SeasonSummary>

	fun with(library: LibraryState, seasons: List<SeasonSummary> = this.seasons): TitleDetails

	data class Movie(val movie: MovieDetails) : TitleDetails {
		override val key get() = movie.key
		override val title get() = movie.title
		override val originalTitle get() = movie.originalTitle
		override val trailer get() = movie.trailer
		override val cast get() = movie.cast
		override val crew get() = movie.crew
		override val library get() = movie.library
		override val seasons get() = emptyList<SeasonSummary>()

		override fun with(library: LibraryState, seasons: List<SeasonSummary>) = Movie(movie.copy(library = library))
	}

	data class Series(val series: SeriesDetails) : TitleDetails {
		override val key get() = series.key
		override val title get() = series.title
		override val originalTitle get() = series.originalTitle
		override val trailer get() = series.trailer
		override val cast get() = series.cast
		override val crew get() = series.crew
		override val library get() = series.library
		override val seasons get() = series.seasons

		override fun with(library: LibraryState, seasons: List<SeasonSummary>) = Series(series.copy(library = library, seasons = seasons))
	}
}

internal val DisplayStatus.isUnderway: Boolean
	get() = this == DisplayStatus.REQUESTED || this == DisplayStatus.APPROVED || this == DisplayStatus.DOWNLOADING

internal val DisplayStatus.isInLibrary: Boolean
	get() = this == DisplayStatus.AVAILABLE || this == DisplayStatus.PARTIALLY_AVAILABLE

/** The details as they are once [request] exists, until the server has been asked again. */
internal fun TitleDetails.withRequest(request: SeerrRequest): TitleDetails {
	val status = request.displayStatus.takeIf { it.isUnderway || it == DisplayStatus.AVAILABLE }
		?: if (request.status == RequestStatus.PENDING) DisplayStatus.REQUESTED else DisplayStatus.APPROVED
	val numbers = request.seasons.map { it.number }
	return with(
		library = library.copy(
			status = if (seasons.isNotEmpty() && library.status.isInLibrary) DisplayStatus.PARTIALLY_AVAILABLE else status,
			ownRequests = listOf(request) + library.ownRequests.filter { it.id != request.id },
		),
		seasons = seasons.map { if (it.number in numbers) it.copy(status = status) else it },
	)
}

/** The details without the own request [id], which was still waiting. */
internal fun TitleDetails.withoutRequest(id: Int): TitleDetails {
	val gone = library.ownRequests.firstOrNull { it.id == id } ?: return this
	val left = library.ownRequests - gone
	val isWanted = library.requestedByOthers || left.any { it.status == RequestStatus.PENDING || it.status == RequestStatus.APPROVED }
	val numbers = gone.seasons.map { it.number }
	return with(
		library = library.copy(
			status = if (library.status == DisplayStatus.REQUESTED && !isWanted) DisplayStatus.NOT_IN_LIBRARY else library.status,
			ownRequests = left,
		),
		seasons = seasons.map {
			if (it.number in numbers && it.status == DisplayStatus.REQUESTED) it.copy(status = DisplayStatus.NOT_IN_LIBRARY) else it
		},
	)
}
