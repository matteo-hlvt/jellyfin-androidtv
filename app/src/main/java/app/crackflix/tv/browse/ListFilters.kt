package app.crackflix.tv.browse

import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.Choice
import app.crackflix.tv.ui.browse.ChoiceGroup
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.FilterToggle
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.SeriesStatus
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/**
 * The filters of a list of movies, series or episodes, and what they mean to the server.
 *
 * @param kind what the list holds, or null when it can hold anything.
 * @param withGenres false for the list of one genre.
 * @param withFavorites false for a list of favorites.
 */
class ListFilters(
	private val strings: Strings,
	private val kind: BaseItemKind?,
	private val withGenres: Boolean = true,
	private val withFavorites: Boolean = true,
) {
	/**
	 * The filters to choose from.
	 *
	 * @param options what occurs in the library. Until it is known, genres, years and age ratings have nothing to choose from.
	 * @param current keeps what is selected in there.
	 */
	fun control(options: QueryFiltersLegacy? = null, current: FilterControl? = null) = FilterControl(
		toggles = listOfNotNull(
			toggle(Unwatched, R.string.crackflix_filter_unwatched),
			toggle(InProgress, R.string.crackflix_filter_in_progress).takeIf { kind != BaseItemKind.SERIES },
			toggle(Favorites, R.string.crackflix_filter_favorites).takeIf { withFavorites },
		).map { toggle -> toggle.copy(isOn = current?.toggles?.any { it.id == toggle.id && it.isOn } == true) },
		groups = listOfNotNull(
			group(Genre, R.string.crackflix_filter_genre, options?.genres.orEmpty().map { Choice(it, it) }).takeIf { withGenres },
			group(Decade, R.string.crackflix_filter_year, decades(options?.years.orEmpty())),
			group(AgeRating, R.string.crackflix_filter_age_rating, options?.officialRatings.orEmpty().map { Choice(it, it) }),
			resolutions().takeIf { kind == BaseItemKind.MOVIE || kind == BaseItemKind.EPISODE },
			statuses().takeIf { kind == BaseItemKind.SERIES },
		).map { group -> group.copy(selected = current?.groups?.find { it.id == group.id }?.selected.orEmpty()) },
		resultCount = current?.resultCount,
	)

	fun apply(control: FilterControl, request: GetItemsRequest): GetItemsRequest {
		fun isOn(id: String) = control.toggles.any { it.id == id && it.isOn }
		fun chosen(id: String) = control.groups.find { it.id == id }?.selected.orEmpty()

		val filters = request.filters.orEmpty() + listOfNotNull(
			ItemFilter.IS_UNPLAYED.takeIf { isOn(Unwatched) },
			ItemFilter.IS_RESUMABLE.takeIf { isOn(InProgress) },
		)
		val resolution = chosen(Resolution).singleOrNull()
		return request.copy(
			filters = filters.ifEmpty { null },
			isFavorite = if (isOn(Favorites)) true else request.isFavorite,
			genres = chosen(Genre).ifEmpty { null },
			years = chosen(Decade).map(String::toInt).flatMap { it until it + YearsPerDecade }.ifEmpty { null },
			officialRatings = chosen(AgeRating).ifEmpty { null },
			is4k = true.takeIf { resolution == UltraHd },
			isHd = when (resolution) {
				Hd -> true
				Sd -> false
				else -> null
			},
			seriesStatus = chosen(Status).mapNotNull(SeriesStatus::fromNameOrNull).ifEmpty { null },
		)
	}

	private fun toggle(id: String, label: Int) = FilterToggle(id, strings[label])

	private fun group(id: String, label: Int, choices: List<Choice>) = ChoiceGroup(id, strings[label], choices, isMultiple = true)

	private fun decades(years: List<Int>) = years.map { it / YearsPerDecade * YearsPerDecade }.distinct().sortedDescending()
		.map { Choice("$it", strings[R.string.crackflix_filter_decade, it]) }

	private fun resolutions() = ChoiceGroup(
		Resolution,
		strings[R.string.crackflix_filter_resolution],
		listOf(
			Choice(UltraHd, strings[R.string.crackflix_filter_4k]),
			Choice(Hd, strings[R.string.crackflix_filter_hd], strings[R.string.crackflix_filter_hd_detail]),
			Choice(Sd, strings[R.string.crackflix_filter_sd]),
		),
	)

	private fun statuses() = ChoiceGroup(
		Status,
		strings[R.string.crackflix_filter_status],
		listOf(
			Choice(SeriesStatus.CONTINUING.serialName, strings[R.string.crackflix_filter_continuing]),
			Choice(SeriesStatus.ENDED.serialName, strings[R.string.crackflix_filter_ended]),
		),
	)

	companion object {
		const val Unwatched = "unwatched"
		const val InProgress = "in-progress"
		const val Favorites = "favorites"
		const val Genre = "genre"
		const val Decade = "decade"
		const val AgeRating = "age-rating"
		const val Resolution = "resolution"
		const val Status = "status"
		const val UltraHd = "4k"
		const val Hd = "hd"
		const val Sd = "sd"
		private const val YearsPerDecade = 10
	}
}
