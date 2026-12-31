package app.crackflix.tv.seerr.parse

import app.crackflix.tv.seerr.CastMember
import app.crackflix.tv.seerr.Certification
import app.crackflix.tv.seerr.CollectionSummary
import app.crackflix.tv.seerr.Company
import app.crackflix.tv.seerr.CrewMember
import app.crackflix.tv.seerr.Episode
import app.crackflix.tv.seerr.ExternalRatings
import app.crackflix.tv.seerr.Genre
import app.crackflix.tv.seerr.ImdbRating
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.MovieDetails
import app.crackflix.tv.seerr.RottenTomatoesRating
import app.crackflix.tv.seerr.Season
import app.crackflix.tv.seerr.SeasonSummary
import app.crackflix.tv.seerr.SeriesDetails
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.Trailer

private const val FALLBACK_COUNTRY = "US"

/**
 * Reads the pages of one title.
 *
 * @param accountId The verified account, to tell its requests from those of others.
 * @param country ISO 3166-1 code for the age rating.
 */
internal class DetailsParser(private val accountId: Int, private val country: String?) {
	fun movie(node: Node): MovieDetails? {
		val key = TitleKey(MediaType.MOVIE, node.int("id") ?: return null)
		val credits = node.node("credits")
		return MovieDetails(
			key = key,
			title = node.text("title") ?: node.text("originalTitle") ?: return null,
			originalTitle = node.text("originalTitle"),
			tagline = node.text("tagline"),
			overview = node.text("overview"),
			releaseDate = node.date("releaseDate"),
			certification = certification(node.node("releases")) { country ->
				country.nodes("release_dates").firstNotNullOfOrNull { it.text("certification") }
			},
			runtimeMinutes = node.int("runtime").positive(),
			genres = genres(node.nodes("genres")),
			voteAverage = node.double("voteAverage"),
			voteCount = node.int("voteCount"),
			status = node.text("status"),
			originalLanguage = node.text("originalLanguage"),
			budget = node.long("budget").positive(),
			revenue = node.long("revenue").positive(),
			studios = companies(node.nodes("productionCompanies")),
			trailer = trailer(node.nodes("relatedVideos")),
			cast = cast(credits),
			crew = crew(credits),
			collection = node.node("collection")?.let(::collection),
			keywords = keywords(node),
			posterPath = node.text("posterPath"),
			backdropPath = node.text("backdropPath"),
			imdbId = imdbId(node),
			library = LibraryRecord(node, key, accountId).state(),
		)
	}

	fun series(node: Node): SeriesDetails? {
		val key = TitleKey(MediaType.SERIES, node.int("id") ?: return null)
		val credits = node.node("credits")
		val library = LibraryRecord(node, key, accountId)
		return SeriesDetails(
			key = key,
			title = node.text("name") ?: node.text("originalName") ?: return null,
			originalTitle = node.text("originalName"),
			tagline = node.text("tagline"),
			overview = node.text("overview"),
			firstAirDate = node.date("firstAirDate"),
			lastAirDate = node.date("lastAirDate"),
			certification = certification(node.node("contentRatings")) { it.text("rating") },
			episodeRuntimeMinutes = node.ints("episodeRunTime").firstOrNull().positive(),
			genres = genres(node.nodes("genres")),
			voteAverage = node.double("voteAverage"),
			voteCount = node.int("voteCount"),
			status = node.text("status"),
			inProduction = node.bool("inProduction"),
			originalLanguage = node.text("originalLanguage"),
			numberOfSeasons = node.int("numberOfSeasons"),
			numberOfEpisodes = node.int("numberOfEpisodes"),
			networks = companies(node.nodes("networks")),
			studios = companies(node.nodes("productionCompanies")),
			nextEpisode = node.node("nextEpisodeToAir")?.let(::episode),
			trailer = trailer(node.nodes("relatedVideos")),
			cast = cast(credits),
			crew = crew(credits),
			keywords = keywords(node),
			posterPath = node.text("posterPath"),
			backdropPath = node.text("backdropPath"),
			imdbId = imdbId(node),
			seasons = node.nodes("seasons").mapNotNull { seasonSummary(it, library) }.sortedBy { it.number },
			library = library.state(),
		)
	}

	fun season(node: Node): Season? = Season(
		number = node.int("seasonNumber") ?: return null,
		name = node.text("name"),
		overview = node.text("overview"),
		airDate = node.date("airDate"),
		posterPath = node.text("posterPath"),
		episodes = node.nodes("episodes").map(::episode),
	)

	private fun seasonSummary(node: Node, library: LibraryRecord): SeasonSummary? {
		val number = node.int("seasonNumber") ?: return null
		return SeasonSummary(
			number = number,
			name = node.text("name"),
			overview = node.text("overview"),
			episodeCount = node.int("episodeCount"),
			airDate = node.date("airDate"),
			posterPath = node.text("posterPath"),
			status = library.seasonStatus(number, is4k = false),
			status4k = library.seasonStatus(number, is4k = true),
		)
	}

	private fun episode(node: Node) = Episode(
		season = node.int("seasonNumber"),
		number = node.int("episodeNumber"),
		name = node.text("name"),
		overview = node.text("overview"),
		airDate = node.date("airDate"),
		stillPath = node.text("stillPath"),
		voteAverage = node.double("voteAverage"),
	)

	/** Some countries list a release without a rating, so the search goes on until one has text. */
	private fun certification(ratings: Node?, rating: (Node) -> String?): Certification? {
		val byCountry = ratings?.nodes("results").orEmpty()
		return listOfNotNull(country?.uppercase(), FALLBACK_COUNTRY).distinct().firstNotNullOfOrNull { code ->
			byCountry.filter { it.text("iso_3166_1") == code }.firstNotNullOfOrNull(rating)?.let { Certification(it, code) }
		}
	}

	private fun trailer(videos: List<Node>): Trailer? {
		val youtube = videos.filter { it.text("site").equals("YouTube", ignoreCase = true) && it.text("key") != null }
		val best = youtube.firstOrNull { it.text("type") == "Trailer" } ?: youtube.firstOrNull { it.text("type") == "Teaser" }
		return best?.let { video -> video.text("key")?.let { Trailer(it, video.text("name")) } }
	}

	private fun genres(nodes: List<Node>) = nodes.mapNotNull(::parseGenre)

	private fun companies(nodes: List<Node>) = nodes.mapNotNull { company ->
		company.text("name")?.let { Company(company.int("id"), it, company.text("logoPath")) }
	}

	private fun cast(credits: Node?) = credits?.nodes("cast").orEmpty().mapNotNull { person ->
		val id = person.int("id")
		val name = person.text("name")
		if (id == null || name == null) null else CastMember(id, name, person.text("character"), person.text("profilePath"))
	}

	private fun crew(credits: Node?) = credits?.nodes("crew").orEmpty().mapNotNull { person ->
		val id = person.int("id")
		val name = person.text("name")
		if (id == null || name == null) {
			null
		} else {
			CrewMember(id, name, person.text("job"), person.text("department"), person.text("profilePath"))
		}
	}

	private fun collection(node: Node): CollectionSummary? {
		val id = node.int("id") ?: return null
		val name = node.text("name") ?: return null
		return CollectionSummary(id, name, node.text("posterPath"), node.text("backdropPath"))
	}

	private fun keywords(node: Node) = node.nodes("keywords").mapNotNull { it.text("name") }

	private fun imdbId(node: Node) = node.text("imdbId") ?: node.node("externalIds")?.text("imdbId")
}

internal fun parseGenre(node: Node): Genre? {
	val id = node.int("id") ?: return null
	return node.text("name")?.let { Genre(id, it) }
}

/** `/movie/{id}/ratingscombined` nests by site, `/tv/{id}/ratings` is Rotten Tomatoes alone without a wrapper. */
internal fun parseRatings(node: Node, type: MediaType) = ExternalRatings(
	rottenTomatoes = (if (type == MediaType.MOVIE) node.node("rt") else node)?.let(::rottenTomatoes),
	imdb = node.node("imdb")?.let { imdb ->
		imdb.double("criticsScore")?.let { ImdbRating(it, imdb.int("criticsScoreCount"), imdb.text("url")) }
	},
)

private fun rottenTomatoes(node: Node): RottenTomatoesRating? = RottenTomatoesRating(
	criticsScore = node.int("criticsScore"),
	criticsRating = node.text("criticsRating"),
	audienceScore = node.int("audienceScore"),
	audienceRating = node.text("audienceRating"),
	url = node.text("url"),
).takeIf { it.criticsScore != null || it.audienceScore != null }

/** TMDB writes 0 for amounts and runtimes nobody entered. */
private fun Int?.positive(): Int? = this?.takeIf { it > 0 }
private fun Long?.positive(): Long? = this?.takeIf { it > 0 }
