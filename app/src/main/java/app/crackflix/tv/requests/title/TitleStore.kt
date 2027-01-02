package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.ui.seerr.detail.RequestMenu
import app.crackflix.tv.ui.seerr.detail.RequestSubmission
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds what the page of a title knows, and shows every change to it. All of it belongs to one login: what arrives for another one is
 * dropped. Use it on the main thread.
 */
internal class TitleStore(
	private val key: TitleKey,
	private val server: RequestServer,
	private val pages: TitlePageMapper,
	private val request: Int?,
) {
	private val _data = MutableStateFlow(TitleData(key, request))
	val data: StateFlow<TitleData> = _data.asStateFlow()

	private val _page = MutableStateFlow(pages.page(_data.value))
	val page: StateFlow<SeerrTitlePage> = _page.asStateFlow()

	/** The menu as it was last offered. */
	private var menu: RequestMenu? = null

	/** Raised when the app itself changed something. Details that were asked for before that are out of date. */
	var revision = 0
		private set

	/** Starts over for whoever is signed in now. */
	fun clear() {
		menu = null
		show(TitleData(key, request))
	}

	/** Changes something, unless it belongs to a login that is over. */
	fun update(generation: Long, change: (TitleData) -> TitleData) {
		if (generation == server.generation && generation == _data.value.viewer?.generation) show(change(_data.value))
	}

	/** Makes the page belong to [viewer]. */
	fun begin(viewer: Viewer, change: (TitleData) -> TitleData) {
		if (viewer.generation != server.generation) return
		if (viewer.generation != _data.value.viewer?.generation) clear()
		show(change(_data.value.copy(viewer = viewer)))
	}

	/** Changes the details to what the server has just confirmed. */
	fun correct(generation: Long, change: (TitleDetails) -> TitleDetails, also: (TitleData) -> TitleData = { it }) {
		revision++
		update(generation) { data -> also(data.copy(details = data.details?.let(change))) }
	}

	private fun show(data: TitleData) {
		_data.value = data
		val isBusy = data.submission != RequestSubmission.Idle && data.submission != RequestSubmission.Submitted
		val page = pages.page(data, openMenu = menu.takeIf { data.asking != null && isBusy })
		menu = (page as? SeerrTitlePage.Title)?.state?.menu
		_page.value = page
	}
}
