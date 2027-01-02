package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.shown
import app.crackflix.tv.seerr.CastMember
import app.crackflix.tv.seerr.CrewMember
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.MovieDetails
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.SeriesDetails
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.seerr.detail.RequestMenu
import app.crackflix.tv.ui.seerr.detail.SeerrMetadata
import app.crackflix.tv.ui.seerr.detail.SeerrTitleState
import org.jellyfin.androidtv.R

/** Ids of the rows on the page of a title. */
internal object TitleRow {
	const val Cast = "cast"
	const val Similar = "similar"
	const val Recommendations = "recommendations"
}

/** Turns what is known about a title into its page. */
@Suppress("LongParameterList")
internal class TitlePageMapper(
	private val mapper: RequestMapper,
	private val menus: RequestMenuMapper,
	private val progress: RequestProgressMapper,
	private val words: RequestText,
	private val text: MediaText,
	private val strings: Strings,
) {
	/** @param openMenu stays when the data allows no other, so that the menu can say how its request ended. */
	fun page(data: TitleData, openMenu: RequestMenu? = null): SeerrTitlePage {
		val details = data.details?.takeIf { data.isShown }
		val breadcrumb = listOfNotNull(
			strings[R.string.crackflix_request_title_discover],
			strings[if (data.key.type == MediaType.MOVIE) R.string.crackflix_request_title_movies else R.string.crackflix_request_title_shows],
			details?.title,
		)
		return when {
			data.problem != null -> SeerrTitlePage.Problem(data.problem, breadcrumb)
			details == null -> SeerrTitlePage.Loading(breadcrumb)
			else -> SeerrTitlePage.Title(state(data, details, breadcrumb, openMenu))
		}
	}

	private fun state(data: TitleData, details: TitleDetails, breadcrumb: List<String>, openMenu: RequestMenu?) = SeerrTitleState(
		breadcrumb = breadcrumb,
		info = when (details) {
			is TitleDetails.Movie -> info(details.movie, data)
			is TitleDetails.Series -> info(details.series, data)
		},
		status = data.status.shown,
		metadata = when (details) {
			is TitleDetails.Movie -> metadata(details.movie, data)
			is TitleDetails.Series -> metadata(details.series, data)
		},
		menu = menus.menu(data) ?: openMenu,
		blockedReason = menus.blockedReason(data),
		submission = data.submission,
		request = progress.request(data),
		play = data.playable?.label,
		trailers = listOfNotNull(details.trailer?.takeIf { data.hasTrailer }?.let { Option(it.youtubeKey, it.name.orEmpty()) }),
		rows = listOf(
			cast(details),
			related(TitleRow.Similar, R.string.crackflix_item_similar, data.similar),
			related(TitleRow.Recommendations, R.string.crackflix_request_title_recommendations, data.recommendations),
		),
	)

	private fun info(movie: MovieDetails, data: TitleData) = TitleInfo(
		title = movie.title,
		poster = mapper.poster(movie.title, movie.posterPath),
		backdrop = mapper.backdrop(movie.title, movie.backdropPath),
		facts = mapper.facts(movie),
		chips = mapper.scores(movie.voteAverage, data.ratings),
		tagline = movie.tagline?.ifBlank { null },
		overview = movie.overview?.ifBlank { null },
	)

	private fun info(series: SeriesDetails, data: TitleData) = TitleInfo(
		title = series.title,
		poster = mapper.poster(series.title, series.posterPath),
		backdrop = mapper.backdrop(series.title, series.backdropPath),
		facts = mapper.facts(series),
		chips = mapper.scores(series.voteAverage, data.ratings),
		tagline = series.tagline?.ifBlank { null },
		overview = series.overview?.ifBlank { null },
	)

	private fun metadata(movie: MovieDetails, data: TitleData) = scores(movie.voteAverage, data).copy(
		release = words.release(movie.status),
		language = words.language(movie.originalLanguage),
		budget = movie.budget?.takeIf { it > 0 }?.let(words::dollars),
		studio = movie.studios.firstOrNull()?.name,
	)

	private fun metadata(series: SeriesDetails, data: TitleData) = scores(series.voteAverage, data).copy(
		release = words.release(series.status),
		network = series.networks.firstOrNull()?.name,
		language = words.language(series.originalLanguage),
		nextEpisode = series.nextEpisode?.airDate?.takeIf { it >= words.today }?.let(text::date),
		studio = series.studios.firstOrNull()?.name,
	)

	private fun scores(voteAverage: Double?, data: TitleData) = SeerrMetadata(
		stars = (data.ratings?.imdb?.score?.takeIf { it > 0 } ?: voteAverage?.takeIf { it > 0 })?.let { text.score(it.toFloat()) },
		critics = data.ratings?.rottenTomatoes?.criticsScore?.let { text.percent(it.toFloat()) },
	)

	/** The cast, then whoever the title is known for behind the camera. Everybody once. */
	private fun cast(details: TitleDetails): MediaRow {
		val crew = details.crew.filter { it.job in KnownJobs }
			.groupBy { it.personId }.values
			.map { jobs -> jobs.first().asCast(jobs.mapNotNull(CrewMember::job).distinct().joinToString(", ")) }
		val cards = (details.cast + crew).distinctBy { it.personId }.map(mapper::card)
		return MediaRow(
			id = TitleRow.Cast,
			title = strings[R.string.crackflix_item_cast],
			detail = strings.quantity(R.plurals.crackflix_item_people_count, cards.size),
			style = RowStyle.Cast,
			cards = cards,
		)
	}

	private fun CrewMember.asCast(jobs: String) = CastMember(personId, name, jobs, profilePath)

	private fun related(id: String, title: Int, titles: List<SeerrTitle>?) = MediaRow(
		id = id,
		title = strings[title],
		detail = strings[R.string.crackflix_request_title_from_tmdb],
		cards = titles.orEmpty().map(mapper::card),
		isLoading = titles == null,
	)

	private companion object {
		val KnownJobs = setOf("Director", "Creator", "Writer", "Screenplay", "Novel", "Original Music Composer", "Director of Photography")
	}
}
