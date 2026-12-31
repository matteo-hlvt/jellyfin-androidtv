package app.crackflix.tv.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.search.SearchContent
import app.crackflix.tv.ui.search.SearchState
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * Searches in all [sources] while the user types. What was found last stays on the page until there is something new.
 *
 * @param query what to search for right away.
 * @param sources in the order of their rows. The page does not wait long for any but the first.
 * @param changes emits when results may be out of date for a reason the library does not know about.
 */
class SearchViewModel(
	query: String,
	private val sources: List<SearchSource>,
	private val suggestions: SearchSuggestions,
	private val recent: RecentSearches,
	private val strings: Strings,
	loaders: PageLoaderFactory,
	changes: Flow<Unit> = emptyFlow(),
) : ViewModel() {
	private val _state = MutableStateFlow(SearchState(query = query, recent = recent.all, isSearching = query.isNotBlank()))
	val state: StateFlow<SearchState> = _state.asStateFlow()

	/** What to search for: the text in the field without the spaces around it. */
	private var wanted = query.trim()

	/** The query that the results on the page answer, unless something is still on its way. */
	private var answered: String? = null

	/** The search behind the page. It goes on after the first answer, because rows load more while the user moves along them. */
	private var search: Job? = null
	private var running = emptyList<RunningSearch>()

	/** The searches whose answers are on the page. */
	private var shown = emptyList<RunningSearch>()
	private var suggested = SearchAnswer()
	private var isVisible = false

	private val loader = loaders.create(viewModelScope, ::load)

	init {
		changes.onEach {
			loader.invalidate()
			if (isVisible) loader.onShow()
		}.launchIn(viewModelScope)
	}

	fun onShow() {
		isVisible = true
		loader.onShow()
	}

	fun onHide() {
		isVisible = false
		loader.onHide()
	}

	/** Something about a title has changed. */
	fun refresh() = loader.reload()

	fun onQueryChange(query: String) = onQueryChange(query, Debounce)

	/** What was understood so far. [isFinal] when the user has finished speaking. */
	fun onSpoken(query: String, isFinal: Boolean) {
		onQueryChange(query, Debounce)
		if (isFinal && wanted.isNotEmpty() && wanted != answered) start()
	}

	fun onRowEnd(row: MediaRow) = running.forEach { it.onRowEnd(row.id) }

	fun retry() {
		_state.update { it.copy(content = SearchContent.Idle) }
		start()
	}

	/** Tries again to load a row that failed. Everything else stays on the page meanwhile. */
	fun retryRow() = start()

	fun targetOf(card: MediaCard): SearchTarget? = 
		(shown.map { it.answer.value } + suggested).firstNotNullOfOrNull { it.targets[card.id] }

	/** The user found what they were looking for, which makes the query worth remembering. */
	fun onFound() {
		if (wanted.isEmpty()) return
		recent.remember(wanted)
		_state.update { it.copy(recent = recent.all) }
	}

	fun clearRecent() {
		recent.clear()
		_state.update { it.copy(recent = emptyList()) }
	}

	/** Empties the page, because what is on it belongs to somebody who is no longer there. */
	fun forget() {
		search?.cancel()
		wanted = ""
		answered = null
		running = emptyList()
		shown = emptyList()
		suggested = SearchAnswer()
		_state.value = SearchState()
	}

	private fun onQueryChange(query: String, wait: Duration) {
		_state.update { it.copy(query = query) }
		val text = query.trim()
		if (text == wanted) return
		wanted = text
		when (text) {
			// Back at what is on the page already. The search behind it was stopped by the first letter.
			answered -> {
				_state.update { it.copy(isSearching = false) }
				start(isRefresh = true)
			}

			"" -> {
				search?.cancel()
				answered = null
				shown = emptyList()
				_state.update { it.copy(content = SearchContent.Idle, isSearching = false) }
			}

			else -> start(wait)
		}
	}

	private fun start(wait: Duration = Duration.ZERO, isRefresh: Boolean = false) {
		val query = wanted
		val previous = shown.takeIf { isRefresh }
		search?.cancel()
		if (!isRefresh) _state.update { it.copy(isSearching = true) }
		search = viewModelScope.launch {
			delay(wait)
			val searches = sources.mapIndexed { index, source -> source.start(query, this, previous?.getOrNull(index)) }
			running = searches
			val isLate = MutableStateFlow(false)
			launch {
				delay(Patience)
				isLate.value = true
			}
			combine(combine(searches.map { it.answer }) { it.toList() }, isLate, ::Pair).collect { (answers, late) ->
				show(query, searches, answers, late, isRefresh)
			}
		}
	}

	private fun show(query: String, searches: List<RunningSearch>, answers: List<SearchAnswer>, isLate: Boolean, isRefresh: Boolean) {
		val busy = answers.indexOfFirst { !it.isComplete }
		// Rows of the sources behind the first one that is not done would move down when it finds more.
		val ready = if (busy < 0) answers else answers.take(busy + 1)
		val isEnough = busy < 0 || isLate && busy > 0
		val failure = ready.firstNotNullOfOrNull { it.failure }
		if (isRefresh && !isEnough) return
		if (busy < 0 && answers.any { it.isPartial } || failure != null) loader.invalidate()
		if (isRefresh && failure != null) return
		if (!isEnough && ready.all { it.rows.isEmpty() }) return

		val best = ready.best()
		shown = searches
		answered = query.takeIf { isEnough && failure == null }
		_state.update { it.copy(content = contentOf(query, ready, best?.best?.result, strings), isSearching = !isEnough) }
		if (best != null) searches[ready.indexOf(best)].onBestShown()
	}

	/** Runs when the page is opened, and again when it comes back after something has changed. */
	private suspend fun load() {
		_state.update { it.copy(recent = recent.all) }
		// A search that is still running brings the latest data anyway.
		when {
			wanted.isEmpty() -> Unit
			answered == wanted -> start(isRefresh = true)
			search == null || !_state.value.isSearching -> start()
		}
		// They are in no particular order, so they stay as they are once they are there.
		if (suggested.rows.isEmpty()) {
			try {
				suggested = suggestions.load()
				_state.update { it.copy(suggestions = suggested.rows) }
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to load suggestions")
				loader.invalidate()
			}
		}
	}

	private companion object {
		val Debounce = 400.milliseconds

		/** How long the page waits for sources that come after one that has finished. */
		val Patience = 1500.milliseconds
	}
}
