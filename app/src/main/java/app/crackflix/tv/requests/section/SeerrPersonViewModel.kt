package app.crackflix.tv.requests.section

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.browse.ListPreferences
import app.crackflix.tv.browse.PosterChoice
import app.crackflix.tv.browse.posterChoice
import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.cardId
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.seerr.PersonDetails
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.seerr.browse.SeerrPersonState
import java.time.Clock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import org.jellyfin.androidtv.R

/** An actor or crew member with everything they were part of, whether or not it is in the library. */
internal class SeerrPersonViewModel(
	private val tmdbId: Int,
	private val server: RequestServer,
	private val mapper: SeerrPersonMapper,
	private val preferences: ListPreferences,
	private val strings: Strings,
	clock: Clock,
) : ViewModel() {
	private val filters = PersonFilters(strings)
	private val details = server.client?.let { PillDetails(it.catalog, mapper.titles) }
	private val focused = FocusedDetails(viewModelScope) { card ->
		val credit = find(card)
		if (details != null && credit != null) emitAll(details.of(credit.title.key))
	}

	private var person: PersonDetails? = null
	private var credits = emptyList<PersonCredit>()

	/** The login [person] was loaded for. */
	private var generation: Long? = null
	private var sorting = preferences.sortingOf(List)?.let { CatalogSorting.of(it, CatalogOrder.OfPerson) }
		?: CatalogSorting(CatalogOrder.Released)
	private var filter: FilterControl? = null
	private var posters = 0

	private val _state = MutableStateFlow(mapper.page(null, emptyList()))
	val state: StateFlow<SeerrPersonState> = _state.asStateFlow()

	private val _hasNoAccess = MutableStateFlow(false)

	/** The profile cannot use the request server right now. The section says why and what to do. */
	val hasNoAccess: StateFlow<Boolean> = _hasNoAccess.asStateFlow()

	private val loader = RequestLoader(viewModelScope, server.changes, clock) { load() }

	init {
		focused.details.onEach { publish() }.launchIn(viewModelScope)
		preferences.postersPerRow.onEach {
			posters = it
			publish()
		}.launchIn(viewModelScope)
		// What one profile sees is not for the next one.
		server.client?.state?.onEach { if (generation != null && generationOf(it) != generation) forget() }?.launchIn(viewModelScope)
	}

	fun onShow() {
		_hasNoAccess.value = false
		loader.onShow()
	}

	fun onHide() = loader.onHide()

	fun reload() = loader.reload()

	private fun forget() {
		generation = null
		person = null
		credits = emptyList()
		filter = null
		_state.value = mapper.page(null, emptyList())
		loader.reload()
	}

	private suspend fun load(): Boolean {
		val client = server.client
		if (client == null || !server.isReady()) {
			_hasNoAccess.value = true
			return false
		}
		val login = generationOf(client.state.value)
		when (val result = client.catalog.person(tmdbId)) {
			is SeerrResult.Failure -> {
				onFailure(result.failure)
				return false
			}

			is SeerrResult.Success -> {
				generation = login
				person = result.value
				credits = result.value.credits
				filter = filters.control(credits, filter)
				publish()
				focused.refresh()
				return true
			}
		}
	}

	private fun onFailure(failure: SeerrFailure) {
		val content = when {
			failure.requestProblem == RequestProblem.NoAccess && !failure.isUnusable -> {
				_hasNoAccess.value = true
				return
			}

			person != null -> return
			failure.requestProblem == RequestProblem.Offline -> BrowseContent.Offline
			// The server says the same when TMDB does not answer and when it does not know the person any more.
			else -> BrowseContent.Failed(strings[R.string.crackflix_requests_person_failed])
		}
		_state.value = _state.value.copy(credits = BrowseListing(content))
	}

	fun onFocus(card: String) = focused.onFocus(card)

	fun onSort(sort: SortControl) {
		sorting = CatalogSorting.of(sort) ?: return
		preferences.setSorting(List, sorting.key)
		publish()
	}

	fun onFilter(filter: FilterControl) {
		this.filter = filters.control(credits, filter)
		publish()
	}

	fun onView(group: String, choice: String) {
		if (group == PosterChoice) preferences.setPostersPerRow(choice.toInt())
	}

	private fun find(card: String) = credits.find { it.title.key.cardId == card }

	private fun publish() {
		val person = person ?: return
		val shown = filters.apply(filter, credits).sortedBy(sorting)
		_state.value = mapper.page(person, credits).copy(
			credits = BrowseListing(
				content = BrowseContent.Items(LibraryItems(shown.map(mapper::card))),
				sort = sorting.control(CatalogOrder.OfPerson, strings),
				filter = filter,
				view = posterChoice(strings, posters),
				details = focused.details.value?.let { details -> find(details.id)?.let { mapper.describe(details, it) } },
			),
		)
	}

	private fun generationOf(state: SeerrState) = (state as? SeerrState.ForProfile)?.generation

	private companion object {
		/** Name of the list in what a profile remembers. */
		const val List = "seerr-person"
	}
}
