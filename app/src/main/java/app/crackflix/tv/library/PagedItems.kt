package app.crackflix.tv.library

import app.crackflix.tv.ui.model.MediaCard
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber

/** What is known about a list on the server. */
data class ItemList(
	/** One entry per item, null while its part of the list has not loaded. The list itself is null before the first answer. */
	val cards: List<MediaCard?>? = null,
	/** Why there is no list at all. */
	val failure: Failure? = null,
)

/**
 * A list of library items that has its full length from the start and loads the parts that are looked at. Use it on the main thread.
 *
 * @param request what to list. Its start and limit are ignored.
 */
class PagedItems(
	private val scope: CoroutineScope,
	private val library: LibraryRepository,
	private val request: GetItemsRequest,
	private val card: (BaseItemDto) -> MediaCard,
) {
	private val _state = MutableStateFlow(ItemList())
	val state: StateFlow<ItemList> = _state.asStateFlow()

	private val items = HashMap<String, BaseItemDto>()

	/** Pages that are loading or up to date. */
	private val pages = HashMap<Int, Job>()
	private var visible = IntRange.EMPTY
	private val retry = Retry(scope, ::loadVisible)

	/** The item behind the card with this [id]. */
	fun itemOf(id: String): BaseItemDto? = items[id]

	/** The cells in [range] are on screen: loads them and what surrounds them. A part that failed before is tried again. */
	fun show(range: IntRange) {
		visible = range
		retry.reset()
		loadVisible()
	}

	private fun loadVisible() {
		// Before the first answer nobody knows how long the list is.
		if (_state.value.cards != null) (pagesAround(visible) - pages.keys).forEach { page ->
			// It can be over before launch returns, so it has to be known before it starts.
			val job = scope.launch(start = CoroutineStart.LAZY) {
				try {
					merge(mapOf(page to fetch(page)))
					loadVisible()
				} catch (error: ApiClientException) {
					Timber.w(error, "Unable to load page $page of a list")
					pages.remove(page)
					retry.later()
				}
			}
			pages[page] = job
			job.start()
		}
	}

	/**
	 * Loads what is on screen again. Everything else stays as it is until it comes on screen.
	 *
	 * @return why it did not work. What was there before is left in place then.
	 */
	suspend fun refresh(): Failure? {
		val wanted = pagesAround(visible).ifEmpty { listOf(0) }
		val results = try {
			coroutineScope { wanted.map { page -> async { page to fetch(page) } }.awaitAll() }.toMap()
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to load a list")
			val failure = Failure.of(error)
			if (_state.value.cards == null) _state.value = ItemList(failure = failure)
			return failure
		}
		pages.values.forEach(Job::cancel)
		pages.clear()
		wanted.forEach { pages[it] = LoadedPage }
		merge(results)
		// The user may have scrolled on in the meantime.
		loadVisible()
		return null
	}

	private suspend fun fetch(page: Int): BaseItemDtoQueryResult =
		library.items(request.copy(startIndex = page * PageSize, limit = PageSize, enableTotalRecordCount = true))

	private fun merge(results: Map<Int, BaseItemDtoQueryResult>) {
		val total = results.values.last().totalRecordCount
		val previous = _state.value.cards.orEmpty()
		val cards = MutableList(total) { previous.getOrNull(it) }
		val fresh = HashSet<String>()
		for ((page, result) in results) {
			for (offset in 0 until PageSize) {
				val index = page * PageSize + offset
				val item = result.items.getOrNull(offset)
				if (index < total) cards[index] = item?.takeIf { fresh.add(it.id.toString()) }?.let(card)
				if (item != null) items[item.id.toString()] = item
			}
		}

		// The list changed since another part was loaded, and an item moved here from there. It cannot be in two places at once.
		cards.forEachIndexed { index, card ->
			val page = index / PageSize
			if (card != null && page !in results && card.id in fresh) {
				cards[index] = null
				pages.remove(page)?.cancel()
			}
		}
		_state.value = ItemList(cards)
	}

	private fun pagesAround(range: IntRange): List<Int> {
		if (range.isEmpty()) return emptyList()
		val last = _state.value.cards?.lastIndex ?: Int.MAX_VALUE
		val from = (range.first - Margin).coerceAtLeast(0)
		val to = (range.last + Margin).coerceAtMost(last)
		return (from / PageSize..to / PageSize).toList()
	}

	companion object {
		const val PageSize = 64

		/** Cells to load beyond the visible ones, so scrolling does not run into placeholders. */
		private const val Margin = 32

		private val LoadedPage = Job().apply { complete() }
	}
}
