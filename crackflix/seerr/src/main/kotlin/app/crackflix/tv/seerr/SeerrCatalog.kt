package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.parse.DetailsParser
import app.crackflix.tv.seerr.parse.Node
import app.crackflix.tv.seerr.parse.TitleParser
import app.crackflix.tv.seerr.parse.asNodes
import app.crackflix.tv.seerr.parse.parseGenre
import app.crackflix.tv.seerr.parse.parseRatings
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

/**
 * Titles and people as the active, linked profile sees them. Every read fails with [SeerrFailure.ProfileChanged] if the profile
 * changes before the answer is there. Pages count from 1.
 */
class SeerrCatalog internal constructor(
	private val calls: Calls,
	private val details: Details,
	private val config: SeerrConfig,
) {
	/** @param type Null mixes movies and series. People and collections in the mixture are left out. */
	suspend fun trending(type: MediaType? = null, page: Int = 1, window: TrendingWindow = TrendingWindow.WEEK) = titles(
		listOf("discover", "trending"),
		listOf("mediaType" to (type?.wire ?: "all"), "timeWindow" to window.wire) + paging(page),
		type,
	)

	suspend fun movies(filter: MovieFilter = MovieFilter(), page: Int = 1) =
		titles(listOf("discover", "movies"), filter.query() + ("page" to page.toString()), MediaType.MOVIE)

	suspend fun series(filter: SeriesFilter = SeriesFilter(), page: Int = 1) =
		titles(listOf("discover", "tv"), filter.query() + ("page" to page.toString()), MediaType.SERIES)

	suspend fun upcoming(type: MediaType, page: Int = 1) =
		titles(listOf("discover", type.collectionPath, "upcoming"), paging(page), type)

	suspend fun recommendations(key: TitleKey, page: Int = 1) = titles(key.path + "recommendations", paging(page), key.type)

	suspend fun similar(key: TitleKey, page: Int = 1) = titles(key.path + "similar", paging(page), key.type)

	/** Collections in the results are left out. A blank query gives an empty page without a call. */
	suspend fun search(query: String, page: Int = 1): SeerrResult<Page<SearchResult>> {
		if (query.isBlank()) return SeerrResult.Success(Page(emptyList(), page = 1, totalPages = 1, totalResults = 0))
		return calls.read(get(listOf("search"), listOf("query" to query.trim()) + paging(page))) { ok, _ ->
			ok.node?.let { TitleParser.page(it, TitleParser::searchResult) }
		}
	}

	suspend fun genres(type: MediaType): SeerrResult<List<Genre>> =
		calls.read(get(listOf("genres", type.wire), language())) { ok, _ -> ok.answer.json.asNodes().mapNotNull(::parseGenre) }

	suspend fun movie(tmdbId: Int): SeerrResult<MovieDetails> = calls.perform { login -> details.movie(login, tmdbId) }

	suspend fun series(tmdbId: Int): SeerrResult<SeriesDetails> = calls.perform { login -> details.series(login, tmdbId) }

	/** A season with its episodes. */
	suspend fun season(seriesId: Int, number: Int): SeerrResult<Season> =
		calls.read(get(TitleKey(MediaType.SERIES, seriesId).path + listOf("season", number.toString()), language())) { ok, account ->
			ok.node?.let { DetailsParser(account.id, config.country()).season(it) }
		}

	/** Ratings of other sites. Slow, because Seerr asks those sites; read it after the details. No ratings is not a failure. */
	suspend fun ratings(key: TitleKey): SeerrResult<ExternalRatings> {
		val path = key.path + if (key.type == MediaType.MOVIE) "ratingscombined" else "ratings"
		val result = calls.read(get(path, emptyList())) { ok, _ -> ok.node?.let { parseRatings(it, key.type) } }
		val none = result is SeerrResult.Failure && result.failure == SeerrFailure.NotFound
		return if (none) SeerrResult.Success(ExternalRatings(null, null)) else result
	}

	suspend fun person(tmdbId: Int): SeerrResult<PersonDetails> = calls.perform { login ->
		coroutineScope {
			val path = listOf("person", tmdbId.toString())
			val details = async { calls.fetch(login, get(path, language())) }
			val credits = async { calls.fetch(login, get(path + "combined_credits", language())) }
			when (val answer = details.await()) {
				is Outcome.Failed -> SeerrResult.Failure(answer.failure)
				is Outcome.Ok -> when (val list = credits.await()) {
					is Outcome.Failed -> SeerrResult.Failure(list.failure)
					is Outcome.Ok -> answer.node?.let { person -> list.node?.let { TitleParser.personDetails(person, it) } }
						?.let { SeerrResult.Success(it) }
						?: SeerrResult.Failure(SeerrFailure.UnexpectedAnswer)
				}
			}
		}
	}

	private suspend fun titles(path: List<String>, query: List<Pair<String, String>>, type: MediaType?): SeerrResult<Page<SeerrTitle>> =
		calls.read(get(path, query)) { ok, _ ->
			ok.node?.let { list: Node -> TitleParser.page(list) { TitleParser.title(it, type) } }
		}

	private fun get(path: List<String>, query: List<Pair<String, String>>) = ApiCall(Method.GET, path, query)

	private fun paging(page: Int) = listOf("page" to page.coerceAtLeast(1).toString()) + language()

	/** Not for the two filterable lists: there, Seerr reads `language` as "originally made in". */
	private fun language() = listOfNotNull(config.language()?.let { "language" to it })
}

enum class TrendingWindow(internal val wire: String) { DAY("day"), WEEK("week") }

private val MediaType.collectionPath: String get() = if (this == MediaType.MOVIE) "movies" else "tv"

internal val TitleKey.path: List<String> get() = listOf(type.wire, tmdbId.toString())
