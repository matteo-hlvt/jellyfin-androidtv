package app.crackflix.tv.requests.section

import app.crackflix.tv.seerr.DiscoverFilter
import app.crackflix.tv.seerr.Genre
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.Choice
import app.crackflix.tv.ui.browse.ChoiceGroup
import app.crackflix.tv.ui.browse.FilterControl
import java.time.LocalDate
import java.util.Locale
import org.jellyfin.androidtv.R

/** The filters of all movies or series on TMDB, and what they mean to the request server. */
internal class CatalogFilters(private val strings: Strings, private val type: MediaType, private val today: () -> LocalDate) {
	/**
	 * The filters to choose from.
	 *
	 * @param genres empty until they are known, which leaves nothing to choose from.
	 * @param current keeps what is selected in there.
	 */
	fun control(genres: List<Genre> = emptyList(), current: FilterControl? = null) = FilterControl(
		groups = listOf(
			ChoiceGroup(
				GenreGroup,
				strings[R.string.crackflix_filter_genre],
				genres.map { Choice("${it.id}", it.name) }.sortedBy { it.label },
				isMultiple = true,
			),
			ChoiceGroup(YearGroup, strings[R.string.crackflix_filter_year], years()),
			ChoiceGroup(ScoreGroup, strings[R.string.crackflix_requests_score], Scores.map(::score)),
			ChoiceGroup(LanguageGroup, strings[R.string.crackflix_requests_language], languages()),
		).map { group -> group.copy(selected = current?.groups?.find { it.id == group.id }?.selected.orEmpty()) },
		resultCount = current?.resultCount,
	)

	fun apply(control: FilterControl, sorting: CatalogSorting): DiscoverFilter {
		fun chosen(id: String) = control.groups.find { it.id == id }?.selected.orEmpty()
		val years = chosen(YearGroup).singleOrNull()?.split(YearSeparator)?.map(String::toInt)
		val score = chosen(ScoreGroup).singleOrNull()?.toDouble()
		val end = years?.let { LocalDate.of(it.last(), DecemberMonth, LastOfDecember) }
		// What somebody announced for some year is not the newest there is. Discover has rows for what comes next.
		val latest = today().takeIf { sorting.order == CatalogOrder.Released }
		return DiscoverFilter(
			genreIds = chosen(GenreGroup).mapTo(HashSet(), String::toInt),
			from = years?.let { LocalDate.of(it.first(), 1, 1) },
			to = listOfNotNull(end, latest).minOrNull(),
			originalLanguage = chosen(LanguageGroup).singleOrNull(),
			minScore = score,
			minVotes = listOfNotNull(sorting.order.minVotes(type), VotesForScore.takeIf { score != null }).maxOrNull(),
		)
	}

	/** This year and the last one, then decades. */
	private fun years(): List<Choice> {
		val year = today().year
		val recent = listOf(year, year - 1).map { Choice("$it$YearSeparator$it", "$it") }
		val decades = (year / YearsPerDecade * YearsPerDecade downTo FirstDecade step YearsPerDecade)
			.map { Choice("$it$YearSeparator${it + YearsPerDecade - 1}", strings[R.string.crackflix_filter_decade, it]) }
		return recent + decades
	}

	/** As the pill writes scores: in percent. */
	private fun score(points: Int) = Choice("$points", strings[R.string.crackflix_requests_score_or_higher, points * PercentPerPoint])

	private fun languages(): List<Choice> {
		val locale = Locale.getDefault()
		return Languages.map { code ->
			Choice(code, Locale.forLanguageTag(code).getDisplayLanguage(locale).replaceFirstChar { it.titlecase(locale) })
		}.sortedBy { it.label }
	}

	companion object {
		const val GenreGroup = "genre"
		const val YearGroup = "year"
		const val ScoreGroup = "score"
		const val LanguageGroup = "language"

		private const val YearSeparator = '-'
		private const val YearsPerDecade = 10
		private const val FirstDecade = 1920
		private const val DecemberMonth = 12
		private const val LastOfDecember = 31
		private const val PercentPerPoint = 10

		/** Fewer votes say little about a title. */
		private const val VotesForScore = 50
		private val Scores = listOf(8, 7, 6, 5)

		/** Where most titles come from. A list of all languages would take longer to go through than a search. */
		private val Languages = listOf("ar", "da", "de", "en", "es", "fi", "fr", "hi", "it", "ja", "ko", "nl", "no", "pl", "pt", "sv", "tr", "zh")
	}
}
