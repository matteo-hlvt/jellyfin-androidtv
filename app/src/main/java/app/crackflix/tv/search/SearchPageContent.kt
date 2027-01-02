package app.crackflix.tv.search

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.notice
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.requests.search.titleKey
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.search.SearchContent
import app.crackflix.tv.ui.search.TopResult

/** The answer with the best match of all, or null when there is none to show. */
internal fun List<SearchAnswer>.best(): SearchAnswer? {
	val regular = filter { it.best?.isLastResort == false }.minByOrNull { it.best!!.rank }
	if (regular != null) return regular
	return firstOrNull { it.best != null }?.takeIf { last -> all { it === last || it.rows.isEmpty() && it.failure == null } }
}

/** Puts the answers of all sources on one page. A page without any usable answer says what went wrong. */
internal fun contentOf(query: String, answers: List<SearchAnswer>, top: TopResult?, strings: Strings): SearchContent {
	val failure = answers.firstNotNullOfOrNull { it.failure }
	return when {
		failure == Failure.SignedOut -> SearchContent.Blocked(strings.notice(failure))
		failure == null || answers.any { it.failure == null && it.rows.isNotEmpty() } -> SearchContent.Results(
			query = query,
			top = top,
			rows = rowsOf(answers, top),
			notices = answers.fold(emptyMap()) { all, answer -> all + answer.notices },
		)

		failure == Failure.Offline -> SearchContent.Offline
		else -> SearchContent.Failed()
	}
}

/** Every title once: not below when it is on top, and not from another source when the library has it. */
private fun rowsOf(answers: List<SearchAnswer>, top: TopResult?): List<MediaRow> {
	val inLibrary = answers.flatMap { it.targets.values }.mapNotNull { (it as? SearchTarget.InLibrary)?.item?.titleKey?.cardId }
	val known = inLibrary.toSet() + listOfNotNull(top?.card?.id)
	return answers.flatMap { it.rows }.mapNotNull { row ->
		val cards = row.cards.filter { it.id !in known }
		if (cards.isEmpty() && row.cards.isNotEmpty()) null else row.copy(cards = cards)
	}
}
