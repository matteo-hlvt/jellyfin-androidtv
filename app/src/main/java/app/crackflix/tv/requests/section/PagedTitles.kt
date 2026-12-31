package app.crackflix.tv.requests.section

import app.crackflix.tv.library.Retry
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey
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

/**
 * A long list that has its full length from the start and loads the pages that are looked at. Use it on the main thread.
 *
 * TMDB repeats titles from page to page, but a title can only be in one place here. The page that was there first keeps it, and the list
 * gets shorter by one instead of showing a gap.
 */
internal class PagedTitles(private val scope: CoroutineScope, private val load: suspend (page: Int) -> SeerrResult<Page<SeerrTitle>>) {
	/** @property round which refresh it came with. */
	private class Loaded(val titles: List<SeerrTitle>, val round: Int)

	private class Cell(val page: Int, val title: SeerrTitle?)

	private val _titles = MutableStateFlow<List<SeerrTitle?>?>(null)

	/** One entry per title, null while its page has not loaded. The list itself is null before the first answer. */
	val titles: StateFlow<List<SeerrTitle?>?> = _titles.asStateFlow()

	/** Whether a page that was looked at is missing. */
	var isIncomplete = false
		private set

	/** In the order they arrived. */
	private val pages = LinkedHashMap<Int, Loaded>()
	private val loading = HashMap<Int, Job>()
	private var cells = emptyList<Cell>()
	private var round = 0
	private var lastPage = 0
	private var total = 0
	private var visible = IntRange.EMPTY
	private val retry = Retry(scope, ::loadVisible)

	/** The cells in [range] are on screen: loads them and what surrounds them. A page that failed before is tried again. */
	fun show(range: IntRange) {
		visible = range
		retry.reset()
		loadVisible()
	}

	private fun loadVisible() {
		pagesAround(visible).filter { it !in loading && pages[it]?.round != round }.forEach { number ->
			// It can be over before launch returns, so it has to be known before it starts.
			val job = scope.launch(start = CoroutineStart.LAZY) {
				val result = load(number)
				loading -= number
				when (result) {
					is SeerrResult.Failure -> {
						isIncomplete = true
						retry.later()
					}

					is SeerrResult.Success -> {
						merge(mapOf(number to result.value))
						loadVisible()
					}
				}
			}
			loading[number] = job
			job.start()
		}
	}

	/**
	 * Loads what is on screen again. Everything else stays as it is until it comes on screen.
	 *
	 * @return why it did not work. What was there before is left in place then.
	 */
	suspend fun refresh(): SeerrFailure? {
		val wanted = pagesAround(visible).ifEmpty { listOf(1) }
		val results = coroutineScope { wanted.map { page -> async { page to load(page) } }.awaitAll() }
		results.firstNotNullOfOrNull { (_, result) -> result as? SeerrResult.Failure }?.let { return it.failure }
		loading.values.forEach(Job::cancel)
		loading.clear()
		round++
		isIncomplete = false
		merge(results.mapNotNull { (page, result) -> (result as? SeerrResult.Success)?.let { page to it.value } }.toMap())
		// The user may have scrolled on in the meantime.
		loadVisible()
		return null
	}

	private fun merge(results: Map<Int, Page<SeerrTitle>>) {
		for ((number, page) in results) {
			pages -= number
			pages[number] = Loaded(page.items, round)
			lastPage = page.totalPages.coerceIn(1, LastPage)
			total = page.totalResults
		}
		cells = layOut()
		_titles.value = cells.map { it.title }
	}

	private fun layOut(): List<Cell> {
		val places = HashMap<TitleKey, Int>()
		for ((number, page) in pages.entries.sortedByDescending { it.value.round }) page.titles.forEach { places.putIfAbsent(it.key, number) }
		return (1..lastPage).flatMap { number ->
			pages[number]?.titles?.filter { places[it.key] == number }?.distinctBy { it.key }?.map { Cell(number, it) }
				?: List(sizeOf(number)) { Cell(number, null) }
		}
	}

	private fun sizeOf(page: Int) = (total - (page - 1) * PageSize).coerceIn(0, PageSize)

	private fun pagesAround(range: IntRange): List<Int> {
		if (range.isEmpty() || cells.isEmpty()) return emptyList()
		val from = (range.first - Margin).coerceIn(cells.indices)
		val to = (range.last + Margin).coerceIn(cells.indices)
		return (cells[from].page..cells[to].page).toList()
	}

	companion object {
		const val PageSize = 20

		/** Cells to load beyond the visible ones, so scrolling does not run into placeholders. */
		private const val Margin = 16
	}
}
