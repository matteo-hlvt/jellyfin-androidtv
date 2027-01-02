package app.crackflix.tv.browse

import androidx.annotation.StringRes
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.browse.SortField
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/**
 * An order the server can put a list in.
 *
 * @property id identifies the order in the interface and in what a profile remembers.
 * @property by what to sort by. Entries that are equal in all of it are sorted by name.
 */
enum class ListOrder(
	val id: String,
	@param:StringRes val label: Int,
	@param:StringRes val ascending: Int,
	@param:StringRes val descending: Int,
	val startsDescending: Boolean,
	vararg val by: ItemSortBy,
) {
	Name("name", R.string.crackflix_order_name, R.string.crackflix_order_a_z, R.string.crackflix_order_z_a, false, ItemSortBy.SORT_NAME),
	Added(
		"added", R.string.crackflix_order_added, R.string.crackflix_order_oldest, R.string.crackflix_order_newest, true,
		ItemSortBy.DATE_CREATED,
	),
	EpisodeAdded(
		"episode-added", R.string.crackflix_order_episode_added, R.string.crackflix_order_oldest, R.string.crackflix_order_newest, true,
		ItemSortBy.DATE_LAST_CONTENT_ADDED,
	),
	Released(
		"released", R.string.crackflix_order_released, R.string.crackflix_order_oldest, R.string.crackflix_order_newest, true,
		ItemSortBy.PREMIERE_DATE, ItemSortBy.PRODUCTION_YEAR,
	),
	Rating(
		"rating", R.string.crackflix_order_rating, R.string.crackflix_order_lowest, R.string.crackflix_order_highest, true,
		ItemSortBy.COMMUNITY_RATING,
	),
	Critics(
		"critics", R.string.crackflix_order_critics, R.string.crackflix_order_lowest, R.string.crackflix_order_highest, true,
		ItemSortBy.CRITIC_RATING,
	),
	Length(
		"length", R.string.crackflix_order_length, R.string.crackflix_order_shortest, R.string.crackflix_order_longest, false,
		ItemSortBy.RUNTIME,
	),
	AgeRating(
		"age-rating", R.string.crackflix_order_age_rating, R.string.crackflix_order_lowest, R.string.crackflix_order_highest, false,
		ItemSortBy.OFFICIAL_RATING,
	),
	Played(
		"played", R.string.crackflix_order_played, R.string.crackflix_order_oldest, R.string.crackflix_order_newest, true,
		ItemSortBy.DATE_PLAYED,
	),
	Series(
		"series", R.string.crackflix_order_series, R.string.crackflix_order_a_z, R.string.crackflix_order_z_a, false,
		ItemSortBy.SERIES_SORT_NAME, ItemSortBy.PARENT_INDEX_NUMBER, ItemSortBy.INDEX_NUMBER,
	),
	;

	companion object {
		val Movies = listOf(Name, Added, Released, Rating, Critics, Length, AgeRating, Played)
		val Shows = listOf(Name, EpisodeAdded, Added, Released, Rating)
		val Episodes = listOf(Released, Name, Series, Added, Rating, Length)
		val NameOnly = listOf(Name)
	}
}

/** An order with its direction. */
data class Sorting(val order: ListOrder, val isDescending: Boolean = order.startsDescending) {
	/** How a profile remembers it: "name", or "-added" for descending. */
	val key: String get() = if (isDescending) "-${order.id}" else order.id

	/** Whether the letters of the alphabet mark places in the list. */
	val isAlphabetical: Boolean get() = order == ListOrder.Name && !isDescending

	fun applyTo(request: GetItemsRequest): GetItemsRequest {
		val direction = if (isDescending) SortOrder.DESCENDING else SortOrder.ASCENDING
		val byName = listOf(ItemSortBy.SORT_NAME).filterNot(order.by::contains)
		return request.copy(sortBy = order.by.toList() + byName, sortOrder = order.by.map { direction } + byName.map { SortOrder.ASCENDING })
	}

	/** What the bottom line says: "name (A–Z)", "date added (newest first)". */
	fun describe(strings: Strings): String {
		val direction = strings[if (isDescending) order.descending else order.ascending]
		return strings[R.string.crackflix_order_description, strings[order.label].inSentence(), direction.inSentence()]
	}

	companion object {
		/** Reads a [key]. Returns null when [orders] has no such order. */
		fun of(key: String, orders: List<ListOrder>): Sorting? =
			orders.find { it.id == key.removePrefix("-") }?.let { Sorting(it, isDescending = key.startsWith("-")) }

		/** What the user picked in the interface. */
		fun of(control: SortControl): Sorting? = ListOrder.entries.find { it.id == control.selected }?.let { Sorting(it, control.isDescending) }
	}
}

/** "Date added" within a sentence. Leaves "A–Z" as it is. */
internal fun String.inSentence() = if (getOrNull(1)?.isLowerCase() == true) replaceFirstChar(Char::lowercase) else this

/** The control in the toolbar that offers these orders. */
fun List<ListOrder>.control(selected: Sorting, strings: Strings) = SortControl(
	fields = map { order ->
		SortField(
			id = order.id,
			label = strings[order.label],
			ascending = strings[order.ascending],
			descending = strings[order.descending],
			startsDescending = order.startsDescending,
			isAlphabetical = order == ListOrder.Name || order == ListOrder.Series,
		)
	},
	selected = selected.order.id,
	isDescending = selected.isDescending,
)
