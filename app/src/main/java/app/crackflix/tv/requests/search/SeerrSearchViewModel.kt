package app.crackflix.tv.requests.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.search.SearchViewModel
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.search.SearchContent
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R

/**
 * The search page of the request server: a [search] that only runs while the profile it was opened for is connected.
 *
 * @param search ends together with this page.
 */
internal class SeerrSearchViewModel(
	val search: SearchViewModel,
	private val server: RequestServer,
	private val strings: Strings,
) : ViewModel() {
	private val _connection = MutableStateFlow<String?>(null)

	/** "Online · 48 ms", or null while that is not certain. It keeps the time of the last search instead of following every call. */
	val connection: StateFlow<String?> = _connection.asStateFlow()

	private val _mustLeave = MutableStateFlow(false)

	/** Whether this page is of no more use. The section says why and what to do. */
	val mustLeave: StateFlow<Boolean> = _mustLeave.asStateFlow()

	private var isVisible = false
	private var isReady = false
	private var opening: Job? = null

	init {
		addCloseable { search.viewModelScope.cancel() }
	}

	fun onShow() {
		isVisible = true
		when {
			mustLeave.value -> Unit
			isReady -> search.onShow()
			opening?.isActive != true -> opening = viewModelScope.launch { open() }
		}
	}

	fun onHide() {
		isVisible = false
		search.onHide()
	}

	private suspend fun open() {
		val client = server.client
		val isConnected = server.isReady()
		val login = client?.state?.value as? SeerrState.Linked
		if (!isConnected || login == null) return leave()
		isReady = true
		viewModelScope.launch {
			client.state.first { it.hasEnded(login) }
			leave()
		}
		viewModelScope.launch {
			// One value for every search, however often its results change afterwards.
			search.state.map { (it.content !is SearchContent.Offline) to (it.content as? SearchContent.Results)?.query }.distinctUntilChanged()
				.collect { (isOnline, _) -> _connection.value = if (isOnline) label() else null }
		}
		if (isVisible) search.onShow()
	}

	private fun leave() {
		search.forget()
		_connection.value = null
		_mustLeave.value = true
	}

	private fun label(): String {
		val time = server.answerTime.value
		return when {
			server.isDemo -> strings[R.string.crackflix_request_search_demo]
			time == null -> strings[R.string.crackflix_request_search_online]
			else -> strings[R.string.crackflix_request_search_online_time, time.inWholeMilliseconds]
		}
	}

	/** Whether what was read for [login] may no longer be shown. A server that is only out of reach does not count. */
	private fun SeerrState.hasEnded(login: SeerrState.Linked): Boolean = when (this) {
		is SeerrState.Unavailable -> SeerrFailure.Access(problem).requestProblem == RequestProblem.NoAccess
		SeerrState.NoProfile, is SeerrState.NotLinked, is SeerrState.OtherServer -> true
		is SeerrState.ForProfile -> generation != login.generation
	}
}
