package app.crackflix.tv.requests.section

import androidx.annotation.StringRes
import app.crackflix.tv.browse.inSentence
import app.crackflix.tv.seerr.DiscoverFilter
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.MovieFilter
import app.crackflix.tv.seerr.MovieSort
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.SeerrCatalog
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.SeriesFilter
import app.crackflix.tv.seerr.SeriesSort
import app.crackflix.tv.seerr.SortDirection
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.browse.SortField
import org.jellyfin.androidtv.R

/**
 * An order for the titles on TMDB or for the work of a person.
 *
 * @property id identifies the order in the interface and in what a profile remembers.
 * @property forSeries null when TMDB cannot sort series this way.
 */
internal enum class CatalogOrder(
	val id: String,
	@param:StringRes val label: Int,
	@param:StringRes val ascending: Int,
	@param:StringRes val descending: Int,
	val startsDescending: Boolean,
	val forMovies: MovieSort,
	val forSeries: SeriesSort?,
) {
	Popularity(
		"popularity", R.string.crackflix_requests_order_popularity, R.string.crackflix_order_lowest, R.string.crackflix_order_highest, true,
		MovieSort.POPULARITY, SeriesSort.POPULARITY,
	),
	Released(
		"released", R.string.crackflix_order_released, R.string.crackflix_order_oldest, R.string.crackflix_order_newest, true,
		MovieSort.RELEASE_DATE, SeriesSort.FIRST_AIR_DATE,
	),
	Score(
		"score", R.string.crackflix_requests_score, R.string.crackflix_order_lowest, R.string.crackflix_order_highest, true,
		MovieSort.SCORE, SeriesSort.SCORE,
	),
	Title(
		"title", R.string.crackflix_requests_order_title, R.string.crackflix_order_a_z, R.string.crackflix_order_z_a, false,
		MovieSort.TITLE, null,
	),
	;

	/**
	 * How many people must have rated a title for it to be listed. Otherwise a single vote decides about the best title, the first pages
	 * by date belong to entries without a picture, and the ten thousand titles TMDB delivers end before the letter B.
	 */
	fun minVotes(type: MediaType): Int? = when (this) {
		Popularity -> null
		Released -> 10
		Score, Title -> if (type == MediaType.MOVIE) 300 else 200
	}

	companion object {
		fun of(type: MediaType) = if (type == MediaType.MOVIE) entries.toList() else entries.filter { it.forSeries != null }

		val OfPerson = listOf(Released, Title, Score)
	}
}

/** An order with its direction. */
internal data class CatalogSorting(val order: CatalogOrder, val isDescending: Boolean = order.startsDescending) {
	/** How a profile remembers it: "title", or "-popularity" for descending. */
	val key: String get() = if (isDescending) "-${order.id}" else order.id

	/** "release date (newest first)" */
	fun describe(strings: Strings): String {
		val direction = strings[if (isDescending) order.descending else order.ascending]
		return strings[R.string.crackflix_order_description, strings[order.label].inSentence(), direction.inSentence()]
	}

	fun control(orders: List<CatalogOrder>, strings: Strings) = SortControl(
		fields = orders.map { order ->
			SortField(
				id = order.id,
				label = strings[order.label],
				ascending = strings[order.ascending],
				descending = strings[order.descending],
				startsDescending = order.startsDescending,
				isAlphabetical = order == CatalogOrder.Title,
			)
		},
		selected = order.id,
		isDescending = isDescending,
	)

	companion object {
		/** Reads a [key]. Returns null when [orders] has no such order. */
		fun of(key: String, orders: List<CatalogOrder>): CatalogSorting? =
			orders.find { it.id == key.removePrefix("-") }?.let { CatalogSorting(it, isDescending = key.startsWith("-")) }

		/** What the user picked in the interface. */
		fun of(control: SortControl): CatalogSorting? =
			CatalogOrder.entries.find { it.id == control.selected }?.let { CatalogSorting(it, control.isDescending) }
	}
}

/** A page of all movies or series that pass [filter]. */
internal suspend fun SeerrCatalog.titles(
	type: MediaType,
	sorting: CatalogSorting,
	filter: DiscoverFilter,
	page: Int,
): SeerrResult<Page<SeerrTitle>> {
	val direction = if (sorting.isDescending) SortDirection.DESCENDING else SortDirection.ASCENDING
	return when (type) {
		MediaType.MOVIE -> movies(MovieFilter(sorting.order.forMovies, direction, filter), page)
		MediaType.SERIES -> series(SeriesFilter(sorting.order.forSeries ?: SeriesSort.POPULARITY, direction, filter), page)
	}
}
