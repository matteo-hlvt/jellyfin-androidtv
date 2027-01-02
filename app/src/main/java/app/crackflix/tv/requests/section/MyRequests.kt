package app.crackflix.tv.requests.section

import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.library.Retry
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.requests.route
import app.crackflix.tv.requests.shown
import app.crackflix.tv.requests.title.isUnderway
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.Quotas
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrRequests
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.TitledRequest
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.seerr.browse.RequestFilter
import app.crackflix.tv.ui.seerr.browse.RequestQuota
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/**
 * What the profile asked for, newest first. The server cannot filter as people think, and does not know declined requests as a group at
 * all, so the filters work here, on what has been loaded: it goes on loading until the screen is full or the list is at its end.
 */
internal class MyRequests(
	private val scope: CoroutineScope,
	private val requests: SeerrRequests,
	details: PillDetails,
	private val cards: RequestCards,
) : SectionList {
	/** The pages from the first one on, without a gap. */
	private val pages = mutableListOf<Page<TitledRequest>>()

	/** Pages whose titles have been looked up. What still lacks one then has none. */
	private val titled = HashSet<Int>()

	/** Requests on screen without a title. A refresh looks for it again, but does not turn them back into placeholders. */
	private val untitled = HashSet<Int>()
	private var filter = RequestFilter.All
	private var wanted = FirstCells
	private var filling: Job? = null
	private val retry = Retry(scope) { if (filling?.isActive != true) fill() }

	/** Why the search for requests that pass the filter ended before the end of the list. */
	private var stuck: SeerrFailure? = null
	private var focusedCard: String? = null
	private var state = TabContent()

	private val _content = MutableStateFlow(state)
	override val content: StateFlow<TabContent> = _content.asStateFlow()

	override var isIncomplete = false
		private set

	private val focused = FocusedDetails(scope) { card -> find(card)?.request?.title?.let { emitAll(details.of(it)) } }

	init {
		focused.details.onEach { publish() }.launchIn(scope)
	}

	override suspend fun load(): SeerrFailure? = coroutineScope {
		val quotas = async { requests.quotas().getOrNull() }
		val failure = refresh()
		// Without an answer the last numbers may be wrong by now.
		state = state.copy(quotas = quotas.await()?.shown.orEmpty())
		publish()
		failure
	}

	/** As far as the last request that is on its way. The server does a lot of work for each page. */
	override suspend fun update(): SeerrFailure? {
		val total = pages.last().totalResults
		var results = list(1..pages.indexOfLast { it.isWaiting } + 1)
		// Something came or went elsewhere, which moves everything after it.
		if (results.any { (it.getOrNull()?.totalResults ?: total) != total }) {
			results = results + list(results.size + 1..pages.size)
			titled.clear()
		}
		results.firstNotNullOfOrNull { (it as? SeerrResult.Failure)?.failure }?.let { return it }
		filling?.cancel()
		results.mapNotNull { it.getOrNull() }.forEachIndexed(pages::set)
		fill()
		return null
	}

	private val Page<TitledRequest>.isWaiting get() = items.any { it.request.displayStatus.isUnderway }

	private suspend fun refresh(): SeerrFailure? {
		filling?.cancel()
		val results = list(1..pages.size.coerceAtLeast(1))
		val failure = results.firstNotNullOfOrNull { (it as? SeerrResult.Failure)?.failure }
		if (failure == null) {
			isIncomplete = false
			stuck = null
			titled.clear()
			pages.clear()
			pages += results.mapNotNull { it.getOrNull() }
			focused.refresh()
		} else if (pages.isEmpty()) {
			state = state.copy(listing = BrowseListing(failure.toContent()))
			_content.value = state
		}
		if (pages.isNotEmpty()) fill()
		return failure
	}

	/** Without the titles, unless they are known from before. */
	private suspend fun list(pages: IntRange) =
		coroutineScope { pages.map { page -> async { requests.mineWithTitles(page = page).first() } }.awaitAll() }

	override fun onShow(range: IntRange) {
		wanted = range.last + 1 + Margin
		retry.reset()
		if (filling?.isActive != true) fill()
	}

	override fun onRequestFilter(filter: RequestFilter) {
		this.filter = filter
		wanted = FirstCells
		stuck = null
		retry.reset()
		publish()
		fill()
	}

	/** Loads what is missing on screen: first the requests, then their titles. */
	private fun fill() {
		filling?.cancel()
		if (pages.isEmpty()) return
		filling = scope.launch {
			do {
				publish()
				val waiting = shown().take(wanted).firstOrNull { isWaiting(it) }
				// The page goes on saying what is wrong until something has arrived.
				stuck = when {
					shown().size < wanted && pages.last().hasNext -> add(list(pages.size + 1..pages.size + 1).single())
					waiting != null -> addTitles(pages.indexOfFirst { waiting in it.items } + 1)
					else -> break
				}
			} while (stuck == null)
			if (stuck != null) {
				isIncomplete = true
				retry.later()
			}
			publish()
		}
	}

	private fun add(result: SeerrResult<Page<TitledRequest>>): SeerrFailure? = when (result) {
		is SeerrResult.Failure -> result.failure
		is SeerrResult.Success -> null.also { pages += result.value }
	}

	private suspend fun addTitles(page: Int): SeerrFailure? {
		var failure: SeerrFailure? = null
		requests.withTitles(pages[page - 1]).collect { result ->
			when (result) {
				is SeerrResult.Failure -> failure = result.failure
				is SeerrResult.Success -> {
					pages[page - 1] = result.value
					publish()
				}
			}
		}
		if (failure != null) return failure
		titled += page
		// Either nobody knows this title any more, or the connection broke. It is worth another try later.
		val missing = pages[page - 1].items.filter { it.summary == null && it.request.title != null }
		if (missing.isNotEmpty()) isIncomplete = true
		missing.mapTo(untitled) { it.request.id }
		return null
	}

	private fun isWaiting(entry: TitledRequest) =
		entry.summary == null && entry.request.title != null && pages.indexOfFirst { entry in it.items } + 1 !in titled

	override fun onFocus(card: String) {
		focusedCard = card
		focused.onFocus(card)
		// Two requests for one series share its details.
		publish()
	}

	override fun routeOf(card: String): Route? = find(card)?.request?.let { it.title?.route?.copy(request = it.id) }

	private fun find(card: String) = pages.firstNotNullOfOrNull { page -> page.items.find { it.cardId == card } }

	/** A request that was made in the meantime pushes the last one of a page to the next. */
	private val all get() = pages.flatMap { it.items }.distinctBy { it.request.id }

	private fun shown() = all.filter { filter == RequestFilter.All || it.request.filter == filter }

	private fun publish() {
		if (pages.isEmpty()) return
		val shown = shown()
		val hasMore = pages.last().hasNext
		val items = shown.map { entry -> if (isWaiting(entry) && entry.request.id !in untitled) null else cards.card(entry) }
		// The length of the whole list is known, that of a filtered one is not.
		val rest = if (filter == RequestFilter.All && hasMore) pages.last().totalResults - all.size else 0
		state = state.copy(
			listing = BrowseListing(
				content = if (items.isEmpty() && hasMore) stuck?.toContent() ?: BrowseContent.Loading
				else BrowseContent.Items(LibraryItems(items + List(rest.coerceAtLeast(0)) { null })),
				details = focused.details.value?.let { details ->
					focusedCard?.let(::find)?.takeIf { it.request.title?.cardId == details.id }?.let { cards.describe(details, it) }
				},
			),
			requestFilter = filter,
			requestDetails = shown.associate { it.cardId to cards.detail(it) },
			isWaiting = pages.any { it.isWaiting },
		)
		_content.value = state
	}

	private companion object {
		/** What the first screen shows, and a little more. */
		const val FirstCells = 24
		const val Margin = 16
	}
}

/** The limits of an account, as far as it has any. */
private val Quotas.shown: List<RequestQuota>
	get() = MediaType.entries.mapNotNull { type ->
		val quota = of(type)
		RequestQuota(type.shown, quota.remaining ?: return@mapNotNull null, quota.limit ?: return@mapNotNull null, quota.days)
	}
