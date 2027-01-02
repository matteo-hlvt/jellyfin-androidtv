package app.crackflix.tv.library

import app.crackflix.tv.ui.component.IndexLetter
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/** The letters of a list sorted by name, and where each of them starts. */
data class Letters(val letters: List<IndexLetter> = emptyList(), val starts: Map<String, Int> = emptyMap())

/** Label for everything in front of A: digits and symbols. */
private const val Symbols = "#"

private const val ParallelRequests = 4

/** Asks the server where the letters start in the list that [request] describes, which has to be sorted by name, A first. */
suspend fun LibraryRepository.letters(request: GetItemsRequest, total: Int): Letters = coroutineScope {
	val alphabet = ('A'..'Z').map { it.toString() }
	val permits = Semaphore(ParallelRequests)
	val starts = alphabet.map { letter ->
		async {
			permits.withPermit {
				items(request.copy(nameLessThan = letter, startIndex = 0, limit = 0, enableTotalRecordCount = true)).totalRecordCount
			}
		}
	}.awaitAll()

	val labels = listOf(Symbols) + alphabet
	val bounds = listOf(0) + starts + total
	val present = labels.indices.filter { bounds[it + 1] > bounds[it] }
	Letters(
		letters = labels.mapIndexed { index, label -> IndexLetter(label, hasItems = index in present) },
		starts = present.associate { labels[it] to bounds[it] },
	)
}
