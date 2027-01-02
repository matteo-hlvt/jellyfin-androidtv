package app.crackflix.tv.seerr

import java.time.LocalDate
import java.util.Locale

enum class SortDirection(internal val wire: String) { ASCENDING("asc"), DESCENDING("desc") }

enum class MovieSort(internal val wire: String) {
	POPULARITY("popularity"),
	RELEASE_DATE("primary_release_date"),
	TITLE("original_title"),
	SCORE("vote_average"),
	VOTES("vote_count"),
	REVENUE("revenue"),
}

/** Seerr has no order by title for series. */
enum class SeriesSort(internal val wire: String) {
	POPULARITY("popularity"),
	FIRST_AIR_DATE("first_air_date"),
	SCORE("vote_average"),
	VOTES("vote_count"),
}

/**
 * What both filters have in common.
 *
 * @property genreIds A title has to be in all of them.
 * @property originalLanguage ISO 639-1 code of the language a title was made in.
 * @property minScore From 0 to 10.
 * @property minVotes Worth setting when sorting by score, or titles with a single vote come first.
 */
data class DiscoverFilter(
	val genreIds: Set<Int> = emptySet(),
	val from: LocalDate? = null,
	val to: LocalDate? = null,
	val originalLanguage: String? = null,
	val minScore: Double? = null,
	val maxScore: Double? = null,
	val minVotes: Int? = null,
	val minRuntimeMinutes: Int? = null,
	val maxRuntimeMinutes: Int? = null,
) {
	internal fun query(dateField: String): List<Pair<String, String>> = listOfNotNull(
		genreIds.takeIf { it.isNotEmpty() }?.let { "genre" to it.sorted().joinToString(",") },
		from?.let { "${dateField}Gte" to it.toString() },
		to?.let { "${dateField}Lte" to it.toString() },
		originalLanguage?.let { "language" to it },
		minScore?.let { "voteAverageGte" to score(it) },
		maxScore?.let { "voteAverageLte" to score(it) },
		minVotes?.let { "voteCountGte" to it.toString() },
		minRuntimeMinutes?.let { "withRuntimeGte" to it.toString() },
		maxRuntimeMinutes?.let { "withRuntimeLte" to it.toString() },
	)

	private fun score(value: Double) = String.format(Locale.ROOT, "%.1f", value.coerceIn(0.0, 10.0))

	companion object {
		/** Titles of the years [first] to [last], both included. */
		fun ofYears(first: Int, last: Int = first) = DiscoverFilter(from = LocalDate.of(first, 1, 1), to = LocalDate.of(last, 12, 31))
	}
}

data class MovieFilter(
	val sort: MovieSort = MovieSort.POPULARITY,
	val direction: SortDirection = SortDirection.DESCENDING,
	val filter: DiscoverFilter = DiscoverFilter(),
) {
	internal fun query() = listOf("sortBy" to "${sort.wire}.${direction.wire}") + filter.query("primaryReleaseDate")
}

data class SeriesFilter(
	val sort: SeriesSort = SeriesSort.POPULARITY,
	val direction: SortDirection = SortDirection.DESCENDING,
	val filter: DiscoverFilter = DiscoverFilter(),
) {
	internal fun query() = listOf("sortBy" to "${sort.wire}.${direction.wire}") + filter.query("firstAirDate")
}
