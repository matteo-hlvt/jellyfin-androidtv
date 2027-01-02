package app.crackflix.tv.requests.section

import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.library.Retry
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.model.MediaRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** TMDB never delivers more pages of a list than this, whatever it says about their number. */
internal const val LastPage = 500

/** A row of [DiscoverRows]. @property load gets a page, counted from 1. */
internal class DiscoverRow(val id: String, val title: String, val load: suspend (page: Int) -> SeerrResult<Page<SeerrTitle>>)

/**
 * Rows of titles. The first ones load at once, the others when focus comes near them, and each one grows while somebody walks along it.
 */
internal class DiscoverRows(
	private val scope: CoroutineScope,
	rows: List<DiscoverRow>,
	details: PillDetails,
	private val mapper: RequestMapper,
) : SectionList {
	private inner class Row(val source: DiscoverRow) {
		/** Null until the row has loaded for the first time. */
		var titles: List<TitleKey>? = null

		/** The page each title was on. */
		val pages = HashMap<TitleKey, Int>()
		var lastPage = 0
		var hasMore = false
		var hasFailed = false
		var loading: Job? = null
		val retry = Retry(scope) { grow(this) }

		/** Whether it is left out, because there is nothing in it. */
		val isHidden: Boolean get() = titles?.isEmpty() ?: hasFailed
	}

	private val rows = rows.map(::Row)

	/** The latest about each title. The same one can be in several rows. */
	private val known = HashMap<TitleKey, SeerrTitle>()
	private var focusedCard: String? = null

	private val _content = MutableStateFlow(TabContent(BrowseListing(BrowseContent.Rows(this.rows.map { it.shown(isLoading = true) }))))
	override val content: StateFlow<TabContent> = _content.asStateFlow()
	override val hasPosters get() = false
	override val isIncomplete get() = rows.any { it.hasFailed }

	private val focused = FocusedDetails(scope) { card -> keyOf(card)?.let { emitAll(details.of(it)) } }

	init {
		focused.details.onEach { details -> updateListing { it.copy(details = details) } }.launchIn(scope)
	}

	override suspend fun load(): SeerrFailure? {
		val wanted = rows.filterIndexed { index, row -> index < FirstRows || row.titles != null || row.hasFailed }
		// With nothing on screen yet, rows wait for those above them again. Otherwise focus would start on whichever answers first.
		if (rows.all { it.titles == null }) wanted.forEach { it.hasFailed = false }
		val failures = coroutineScope {
			wanted.map { row -> async { load(row, page = 1).also { publish() } }.also { row.loading = it } }.awaitAll().filterNotNull()
		}
		val failure = failures.firstOrNull()
		if (failure != null && rows.all { it.titles == null }) updateListing { it.copy(content = failure.toContent()) }
		if (failure == null) {
			refreshFocused()
			focused.refresh()
		}
		if (rows.any { it.titles != null }) loadAhead()
		return failure
	}

	/** The first page of a row has changed most likely. The title somebody looks at has to be right as well. */
	private suspend fun refreshFocused() {
		val key = focusedCard?.let(::keyOf) ?: return
		val row = rows.filter { it.pages[key] != null }.minByOrNull { it.pages.getValue(key) } ?: return
		val page = row.pages.getValue(key)
		if (page > 1 && load(row, page) == null) publish()
	}

	override fun onFocus(card: String) {
		focusedCard = card
		focused.onFocus(card)
		loadAhead()
	}

	/** Loads the rows that come next below the focused one. Those that turn out to have nothing in them do not count. */
	private fun loadAhead() {
		// A title can be in several rows. Looking at the lowest one loads the next row a little early at worst.
		val row = rows.indexOfLast { row -> row.titles.orEmpty().any { it.cardId == focusedCard } }
		val near = rows.take(row + 1) + rows.drop(row + 1).filterNot { it.isHidden }.take(RowsAhead)
		near.filter { it.titles == null && !it.hasFailed && it.loading?.isActive != true }.forEach { next ->
			next.loading = scope.launch {
				load(next, page = 1)
				publish()
				loadAhead()
			}
		}
	}

	override fun onRowEnd(row: String) {
		val grown = rows.find { it.source.id == row } ?: return
		grown.retry.reset()
		grow(grown)
	}

	private fun grow(grown: Row) {
		if (!grown.hasMore || grown.loading?.isActive == true) return
		val count = grown.titles.orEmpty().size
		grown.loading = scope.launch {
			// Lists repeat titles from page to page, so one page may add nothing.
			while (grown.titles.orEmpty().size == count && grown.hasMore) {
				if (load(grown, grown.lastPage + 1) != null) {
					grown.retry.later()
					break
				}
			}
			publish()
		}
	}

	private suspend fun load(row: Row, page: Int): SeerrFailure? = when (val result = row.source.load(page)) {
		is SeerrResult.Failure -> {
			row.hasFailed = true
			result.failure
		}

		is SeerrResult.Success -> {
			row.hasFailed = false
			merge(row, page, result.value)
			null
		}
	}

	private fun merge(row: Row, number: Int, page: Page<SeerrTitle>) {
		page.items.associateByTo(known) { it.key }
		val fresh = page.items.map { it.key }.distinct()
		fresh.filter { it !in row.pages || number == 1 }.forEach { row.pages[it] = number }
		val before = row.titles.orEmpty()
		row.titles = if (number == 1) (fresh + before).distinct() else (before + fresh).distinct()
		if (number >= row.lastPage) {
			row.lastPage = number
			row.hasMore = page.hasNext && number < LastPage
		}
	}

	private fun publish() {
		// From the top down, so focus starts on the first row and nothing moves in above it.
		val answered = rows.takeWhile { it.titles != null || it.hasFailed }.size
		if (rows.all { it.titles == null } && answered >= FirstRows) return
		updateListing { listing ->
			listing.copy(
				content = BrowseContent.Rows(
					rows.mapIndexed { index, row -> row.shown(isLoading = index >= answered) }.filter { it.isLoading || it.cards.isNotEmpty() },
				),
			)
		}
	}

	private fun Row.shown(isLoading: Boolean) = MediaRow(
		id = source.id,
		title = source.title,
		cards = if (isLoading) emptyList() else titles.orEmpty().map { mapper.card(known.getValue(it)) },
		isLoading = isLoading,
	)

	private fun keyOf(card: String) = known.keys.find { it.cardId == card }

	private fun updateListing(change: (BrowseListing) -> BrowseListing) = _content.update { it.copy(listing = change(it.listing)) }

	private companion object {
		/** Two rows fit on the screen, and the next one looks in from below. */
		const val FirstRows = 3
		const val RowsAhead = 2
	}
}
