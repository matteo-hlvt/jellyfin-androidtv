package app.crackflix.tv.browse

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.library.ItemList
import app.crackflix.tv.library.Letters
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.PagedItems
import app.crackflix.tv.library.letters
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.Reflection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber

/** What a [TitleList] holds and how it can be arranged. */
class TitleQuery(
	/** Name of the list in what a profile remembers. */
	val key: String,
	/** What is listed: "All movies". */
	val description: String,
	val request: GetItemsRequest,
	val orders: List<ListOrder>,
	/** The order until the profile picks another one. */
	val firstOrder: Sorting = Sorting(orders.first()),
	val filters: ListFilters? = null,
	/** Whether the profile can choose how many of these cards fit in a row. */
	val hasPosters: Boolean = true,
	val loadFilterOptions: suspend () -> QueryFiltersLegacy = { QueryFiltersLegacy() },
)

/** A grid of titles that loads the parts that are looked at, and that can be sorted and filtered. */
class TitleList(
	private val scope: CoroutineScope,
	private val library: LibraryRepository,
	private val strings: Strings,
	private val preferences: ListPreferences,
	private val query: TitleQuery,
	private val details: suspend (BaseItemDto) -> Reflection?,
	private val card: (BaseItemDto) -> MediaCard,
) : BrowseSource {
	override val hasPosters get() = query.hasPosters

	private var sorting = preferences.sortingOf(query.key)?.let { Sorting.of(it, query.orders) } ?: query.firstOrder
	private var filter = query.filters?.control()
	private var hasFilterOptions = false
	private var filterOptions: Job? = null

	private val _listing = MutableStateFlow(emptyListing())
	override val listing: StateFlow<BrowseListing> = _listing.asStateFlow()

	private val focused = FocusedDetails(scope) { id -> itemOf(id)?.let { details(it) }?.let { emit(it) } }
	private var arrangement = Arrangement()

	init {
		focused.details.onEach { details -> _listing.update { it.copy(details = details) } }.launchIn(scope)
	}

	override suspend fun load(): Failure? {
		val arrangement = arrangement
		var failure: Failure? = null
		// Ends early when the user picks another order or filter in the meantime.
		arrangement.scope.launch { failure = arrangement.load() }.join()
		if (failure == null && arrangement === this.arrangement) {
			focused.refresh()
			// The server takes its time for these. Nothing else has to wait for them.
			if (!hasFilterOptions && filterOptions?.isActive != true) filterOptions = scope.launch { loadFilterOptions() }
		}
		return failure
	}

	override fun itemOf(id: String): BaseItemDto? = arrangement.items.itemOf(id)

	override fun onFocus(id: String) = focused.onFocus(id)

	override fun onShow(range: IntRange) = arrangement.items.show(range)

	override fun onSort(sort: SortControl): Boolean {
		sorting = Sorting.of(sort) ?: return false
		preferences.setSorting(query.key, sorting.key)
		startOver()
		return true
	}

	override fun onFilter(filter: FilterControl): Boolean {
		this.filter = filter.copy(resultCount = null)
		startOver()
		return true
	}

	private fun startOver() {
		arrangement.scope.coroutineContext.job.cancel()
		_listing.value = emptyListing()
		arrangement = Arrangement()
	}

	private fun emptyListing() = BrowseListing(
		sort = query.orders.control(sorting, strings),
		filter = filter,
		legend = strings[R.string.crackflix_list_sorted, query.description, sorting.describe(strings)],
	)

	private suspend fun loadFilterOptions() {
		val filters = query.filters ?: return
		try {
			val options = query.loadFilterOptions()
			hasFilterOptions = true
			filter = filters.control(options, filter)
			_listing.update { it.copy(filter = filter) }
		} catch (error: ApiClientException) {
			Timber.w(error, "Unable to load the filters of ${query.key}")
		}
	}

	/** The list in one order and with one set of filters. */
	private inner class Arrangement {
		private val request = sorting.applyTo(filter?.let { query.filters?.apply(it, query.request) } ?: query.request)
		private val isAlphabetical = sorting.isAlphabetical
		private var letters = Letters()
		private var lettersOf = 0

		val scope = this@TitleList.scope + SupervisorJob(this@TitleList.scope.coroutineContext.job)
		val items = PagedItems(scope, library, request, card)

		init {
			items.state.onEach(::publish).launchIn(scope)
		}

		suspend fun load(): Failure? {
			val failure = items.refresh()
			val count = items.state.value.cards?.size ?: 0
			if (failure == null && isAlphabetical && count != lettersOf) loadLetters(count)
			return failure
		}

		private suspend fun loadLetters(count: Int) {
			try {
				letters = if (count >= ListForLetters) library.letters(request, count) else Letters()
				lettersOf = count
				publish(items.state.value)
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to load the letters of ${query.key}")
			}
		}

		private fun publish(list: ItemList) {
			val cards = list.cards
			filter = filter?.copy(resultCount = cards?.size)
			_listing.update {
				it.copy(
					content = when {
						cards != null -> BrowseContent.Items(LibraryItems(cards, letters.letters, letters.starts))
						list.failure != null -> list.failure.toContent(strings)
						else -> BrowseContent.Loading
					},
					filter = filter,
				)
			}
		}
	}

	companion object {
		/** Shorter lists fit on two screens, where a jump to a letter saves nothing. */
		const val ListForLetters = 40
	}
}
