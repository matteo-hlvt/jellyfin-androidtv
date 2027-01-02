package app.crackflix.tv.search

import app.crackflix.tv.library.Failure
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.search.TopResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import org.jellyfin.sdk.model.api.BaseItemDto
import java.text.Normalizer
import java.util.Locale

/** Something to search in. Every source fills rows of its own, so several share the page. */
fun interface SearchSource {
	/**
	 * Starts looking for [query] in [scope].
	 *
	 * @param previous the search of this source behind what is on the page, when the same query is only brought up to date. Its rows must
	 * not get shorter, because focus may be on the last card.
	 */
	fun start(query: String, scope: CoroutineScope, previous: RunningSearch?): RunningSearch
}

/** One search in one source. It ends with the scope it was started in. */
interface RunningSearch {
	val answer: StateFlow<SearchAnswer>

	/** Focus comes close to the last card of the row with this id. */
	fun onRowEnd(row: String)

	/** The best match of this source is the one on the page. The time to load what only its large card shows. */
	fun onBestShown() = Unit
}

/** What a source has found so far. */
data class SearchAnswer(
	/** In their final order: more rows are only added below. */
	val rows: List<MediaRow> = emptyList(),
	val best: BestMatch? = null,
	/** Takes the place of the cards of a row that could not be loaded, by row id. */
	val notices: Map<String, Notice> = emptyMap(),
	/** What the cards stand for, by their id. */
	val targets: Map<String, SearchTarget> = emptyMap(),
	/** Why the source has no answer at all. It still has a row with a notice, for a page on which other sources work. */
	val failure: Failure? = null,
	val isComplete: Boolean = false,
	/** Whether something is missing that is worth another try the next time the page is shown. */
	val isPartial: Boolean = false,
)

/**
 * The title of a source that fits the query best. The page shows the one with the lowest [rank].
 *
 * @property isLastResort only counts when no other source has found anything.
 */
data class BestMatch(val rank: Int, val result: TopResult, val isLastResort: Boolean = false)

/** Ids of what can be done with the best match. */
object SearchAction {
	const val Play = "play"
	const val Details = "details"
	const val Favorite = "favorite"
	const val Request = "request"
}

/** What a card on the search page stands for. */
sealed interface SearchTarget {
	data class InLibrary(val item: BaseItemDto) : SearchTarget

	/** @property item the same title in the library, once it is certain that this profile can play it. */
	data class OnPage(val route: Route, val item: BaseItemDto? = null) : SearchTarget
}

/** How well [title] fits [query]: 0 when they are the same, 1 when it starts with it, 2 when one of its words does, 3 otherwise. */
fun matchRank(title: String, query: String): Int {
	val words = title.plain()
	val wanted = query.plain()
	return when {
		words == wanted -> 0
		words.startsWith(wanted) -> 1
		" $wanted" in words -> 2
		else -> 3
	}
}

private val Accents = Regex("\\p{Mn}+")
private val Separators = Regex("[^\\p{L}\\p{N}]+")

/** Lower case, without accents and punctuation. */
private fun String.plain(): String =
	Normalizer.normalize(this, Normalizer.Form.NFD).replace(Accents, "").replace(Separators, " ").trim().lowercase(Locale.ROOT)
