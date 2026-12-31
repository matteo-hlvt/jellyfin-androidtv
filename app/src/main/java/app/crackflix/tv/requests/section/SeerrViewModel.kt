package app.crackflix.tv.requests.section

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.browse.ListPreferences
import app.crackflix.tv.browse.PosterChoice
import app.crackflix.tv.browse.posterChoice
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.seerr.browse.ConnectionStatus
import app.crackflix.tv.ui.seerr.browse.SeerrState
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import app.crackflix.tv.ui.theme.ChipTone
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.job
import kotlinx.coroutines.plus
import org.jellyfin.androidtv.R
import app.crackflix.tv.seerr.SeerrState as ClientState

/**
 * The section of the request server: whether the profile can use it, and its tabs.
 *
 * @param first the tab to start on.
 * @param listOf makes the content of a tab. It ends with the scope it gets.
 * @param accessOf makes what decides about the access. It calls back when somebody else signed in.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SeerrViewModel(
	first: SeerrTab,
	private val server: RequestServer,
	private val preferences: ListPreferences,
	private val strings: Strings,
	private val clock: Clock,
	private val listOf: (SeerrClient, SeerrTab, CoroutineScope) -> SectionList,
	accessOf: (CoroutineScope, onLogin: () -> Unit) -> SectionAccess,
) : ViewModel() {
	/** What one login has loaded. Each tab stays loaded for as long as the page is open and nobody else signs in. */
	private inner class Stay(private val client: SeerrClient) {
		val scope = viewModelScope + SupervisorJob(viewModelScope.coroutineContext.job)
		val connection = MutableStateFlow<ConnectionStatus?>(null)
		private val tabs = HashMap<SeerrTab, Tab>()

		fun tab(tab: SeerrTab) = tabs.getOrPut(tab) { Tab(client, listOf(client, tab, scope), this) }
	}

	private inner class Tab(private val client: SeerrClient, val list: SectionList, private val stay: Stay) {
		val loader = RequestLoader(
			stay.scope, server.changes, clock, list::isIncomplete, list.content.map { it.isWaiting }, update = { finish(list.update()) },
		) { finish(list.load()) }

		private suspend fun finish(failure: SeerrFailure?): Boolean {
			when {
				failure == null -> stay.connection.value = online()
				failure.requestProblem == RequestProblem.Offline -> stay.connection.value = offline()
				// The client believes in its connection until it asks again.
				failure.isUnusable && client.state.value is ClientState.Linked -> client.connect()
			}
			return failure == null
		}
	}

	private data class Shown(val tab: SeerrTab, val stay: Stay?)

	private val shown = MutableStateFlow(Shown(first, server.client?.let(::Stay)))
	private var isVisible = false

	val access = accessOf(viewModelScope, ::startOver)

	val state: StateFlow<SeerrState> = combine(access.access, shown.flatMapLatest(::contentOf)) { access, content ->
		content.copy(access = access, connection = content.connection.takeIf { access == SeerrAccess.Ready })
	}.stateIn(viewModelScope, SharingStarted.Eagerly, SeerrState(first, access = access.access.value, source = Source))

	private val current: Tab? get() = shown.value.run { stay?.tab(tab) }

	init {
		access.access.onEach { updateLoader() }.launchIn(viewModelScope)
	}

	private fun contentOf(shown: Shown): Flow<SeerrState> {
		val (tab, stay) = shown
		if (stay == null) return flowOf(SeerrState(tab, source = Source))
		val list = stay.tab(tab).list
		return combine(list.content, preferences.postersPerRow, stay.connection) { content, posters, connection ->
			SeerrState(
				selectedTab = tab,
				listing = if (list.hasPosters) content.listing.copy(view = posterChoice(strings, posters)) else content.listing,
				source = Source,
				connection = connection,
				requestFilter = content.requestFilter,
				requestDetails = content.requestDetails,
				quotas = content.quotas,
			)
		}
	}

	private fun online(): ConnectionStatus {
		val time = server.answerTime.value?.inWholeMilliseconds?.coerceAtLeast(1)
		return when {
			server.isDemo -> ConnectionStatus(strings[R.string.crackflix_requests_demo], ChipTone.Violet)
			time == null -> ConnectionStatus(strings[R.string.crackflix_requests_online])
			else -> ConnectionStatus(strings[R.string.crackflix_requests_online_after, time])
		}
	}

	private fun offline() = ConnectionStatus(strings[R.string.crackflix_requests_offline], ChipTone.Amber)

	fun onShow() {
		isVisible = true
		access.onShow()
		updateLoader()
	}

	fun onHide() {
		isVisible = false
		access.onHide()
		updateLoader()
	}

	/** Nothing is loaded for a page nobody sees, or for a profile that cannot use it. */
	private fun updateLoader() {
		val loader = current?.loader ?: return
		if (isVisible && access.access.value == SeerrAccess.Ready) loader.onShow() else loader.onHide()
	}

	private fun startOver() {
		val client = server.client ?: return
		shown.value.stay?.scope?.cancel()
		shown.value = shown.value.copy(stay = Stay(client))
	}

	fun onSelectTab(tab: SeerrTab) {
		if (tab == shown.value.tab) return
		current?.loader?.onHide()
		shown.value = shown.value.copy(tab = tab)
		updateLoader()
	}

	/** The content of the tab on screen. */
	val list: SectionList? get() = current?.list

	fun reload() {
		current?.loader?.reload()
	}

	fun onSort(sort: SortControl) {
		if (list?.onSort(sort) == true) reload()
	}

	fun onFilter(filter: FilterControl) {
		if (list?.onFilter(filter) == true) reload()
	}

	fun onView(group: String, choice: String) {
		if (group == PosterChoice) preferences.setPostersPerRow(choice.toInt())
	}

	private companion object {
		/** A name, the same in every language. */
		const val Source = "Seerr"
	}
}
