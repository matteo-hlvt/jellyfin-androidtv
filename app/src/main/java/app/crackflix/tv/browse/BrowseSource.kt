package app.crackflix.tv.browse

import app.crackflix.tv.library.Failure
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.model.MediaRow
import kotlinx.coroutines.flow.StateFlow
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto

/** The content of a page or tab, and what the user can change about it. Use it on the main thread. */
interface BrowseSource {
	val listing: StateFlow<BrowseListing>

	/** Whether the profile can choose how many cards fit in a row. */
	val hasPosters: Boolean get() = false

	/**
	 * Loads everything that is on screen again. What was there before stays when that does not work out.
	 *
	 * @return why it is not complete, or null when it is.
	 */
	suspend fun load(): Failure?

	/** The item behind a card or tile. */
	fun itemOf(id: String): BaseItemDto?

	fun onFocus(id: String) = Unit

	/** These cells of a grid are on screen. */
	fun onShow(range: IntRange) = Unit

	fun onRowEnd(row: MediaRow) = Unit

	/** Puts the list in another order. Returns whether it has to be loaded again. */
	fun onSort(sort: SortControl): Boolean = false

	/** Limits the list to what passes [filter]. Returns whether it has to be loaded again. */
	fun onFilter(filter: FilterControl): Boolean = false
}

/** What a page shows that has nothing else to show. */
fun Failure.toContent(strings: Strings): BrowseContent = when (this) {
	Failure.Offline -> BrowseContent.Offline
	Failure.SignedOut -> BrowseContent.Failed(strings[R.string.crackflix_signed_out_message])
	Failure.NotFound, Failure.Server -> BrowseContent.Failed()
}
