package app.crackflix.tv.item

import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.jellyfin.sdk.model.api.BaseItemDto

/** Holds what a page knows, and shows every change to it. Use it on the main thread. */
class ItemStore(details: ItemDetails, private val pages: ItemPageMapper) {
	var details: ItemDetails = details
		private set

	private val _page = MutableStateFlow(pages.page(details))
	val page: StateFlow<ItemPage> = _page.asStateFlow()

	fun update(change: (ItemDetails) -> ItemDetails) {
		details = change(details)
		_page.value = pages.page(details)
	}

	/** Writes the page again, for text that depends on the time. */
	fun redraw() = update { it }

	/** The item behind a card in one of the rows. People are not items: they have no more than an id. */
	fun itemOf(row: MediaRow, card: MediaCard): BaseItemDto? = when (row.id) {
		ItemRow.Similar -> details.similar
		ItemRow.Season -> details.episode.season
		ItemRow.Movies, ItemRow.Shows, ItemRow.Episodes, ItemRow.Others ->
			details.titles ?: details.person?.run { movies.items + shows.items + episodes.items }
		else -> null
	}?.firstOrNull { it.id.toString() == card.id }
}
