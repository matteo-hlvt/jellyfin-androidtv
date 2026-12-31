package app.crackflix.tv.requests.section

import app.crackflix.tv.browse.ListPreferences
import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeerrCatalog
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.browse.SortControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import org.jellyfin.androidtv.R
import timber.log.Timber

/** All movies or all series on TMDB as a grid that can be sorted and filtered. A profile finds its order again, but no filters. */
internal class CatalogGrid(
	private val scope: CoroutineScope,
	private val type: MediaType,
	private val catalog: SeerrCatalog,
	private val filters: CatalogFilters,
	private val strings: Strings,
	private val preferences: ListPreferences,
	details: PillDetails,
	private val mapper: RequestMapper,
) : SectionList {
	private val orders = CatalogOrder.of(type)
	private val list = if (type == MediaType.MOVIE) "seerr-movies" else "seerr-shows"

	private var sorting = preferences.sortingOf(list)?.let { CatalogSorting.of(it, orders) } ?: CatalogSorting(CatalogOrder.Popularity)
	private var filter = filters.control()
	private var genres: Job? = null
	private var hasGenres = false

	private val _content = MutableStateFlow(TabContent(emptyListing()))
	override val content: StateFlow<TabContent> = _content.asStateFlow()

	private var arrangement = Arrangement()
	override val isIncomplete get() = arrangement.titles.isIncomplete

	private val focused = FocusedDetails(scope) { card -> arrangement.keyOf(card)?.let { emitAll(details.of(it)) } }

	init {
		focused.details.onEach { details -> updateListing { it.copy(details = details) } }.launchIn(scope)
	}

	override suspend fun load(): SeerrFailure? {
		val arrangement = arrangement
		var failure: SeerrFailure? = null
		// Ends early when the user picks another order or filter in the meantime.
		arrangement.scope.launch { failure = arrangement.load() }.join()
		if (failure == null && arrangement === this.arrangement) {
			focused.refresh()
			if (!hasGenres && genres?.isActive != true) genres = scope.launch { loadGenres() }
		}
		return failure
	}

	override fun onFocus(card: String) = focused.onFocus(card)

	override fun onShow(range: IntRange) = arrangement.titles.show(range)

	override fun onSort(sort: SortControl): Boolean {
		sorting = CatalogSorting.of(sort) ?: return false
		preferences.setSorting(list, sorting.key)
		startOver()
		return true
	}

	override fun onFilter(filter: FilterControl): Boolean {
		this.filter = filter.copy(resultCount = null)
		startOver()
		return true
	}

	private fun startOver() {
		arrangement.scope.cancel()
		// The first card can be the one that had focus before, whose details are here already.
		_content.value = TabContent(emptyListing().copy(details = focused.details.value))
		arrangement = Arrangement()
	}

	private fun emptyListing() = BrowseListing(sort = sorting.control(orders, strings), filter = filter, legend = legend())

	/** Says so when an order leaves out what hardly anybody has rated. */
	private fun legend(): String {
		val minVotes = sorting.order.minVotes(type)
		val description = when {
			minVotes == null -> strings[if (type == MediaType.MOVIE) R.string.crackflix_list_movies else R.string.crackflix_list_series]
			type == MediaType.MOVIE -> strings[R.string.crackflix_requests_rated_movies, minVotes]
			else -> strings[R.string.crackflix_requests_rated_series, minVotes]
		}
		return strings[R.string.crackflix_list_sorted, description, sorting.describe(strings)]
	}

	private suspend fun loadGenres() {
		when (val result = catalog.genres(type)) {
			is SeerrResult.Failure -> Timber.w("Unable to load the genres for $list")
			is SeerrResult.Success -> {
				hasGenres = true
				filter = filters.control(result.value, filter)
				updateListing { it.copy(filter = filter) }
			}
		}
	}

	private fun updateListing(change: (BrowseListing) -> BrowseListing) = _content.update { it.copy(listing = change(it.listing)) }

	/** The list in one order and with one set of filters. */
	private inner class Arrangement {
		private val sorting = this@CatalogGrid.sorting
		private val query = filters.apply(filter, sorting)

		val scope = this@CatalogGrid.scope + SupervisorJob(this@CatalogGrid.scope.coroutineContext.job)
		val titles = PagedTitles(scope) { page -> catalog.titles(type, sorting, query, page) }

		init {
			titles.titles.filterNotNull().onEach(::publish).launchIn(scope)
		}

		suspend fun load(): SeerrFailure? {
			val failure = titles.refresh()
			if (failure != null && titles.titles.value == null) updateListing { it.copy(content = failure.toContent()) }
			return failure
		}

		fun keyOf(card: String) = titles.titles.value?.find { it?.key?.cardId == card }?.key

		private fun publish(titles: List<SeerrTitle?>) {
			filter = filter.copy(resultCount = titles.size)
			updateListing {
				it.copy(content = BrowseContent.Items(LibraryItems(titles.map { title -> title?.let(mapper::card) })), filter = filter)
			}
		}
	}
}
