package app.crackflix.tv.requests.title

import app.crackflix.tv.item.ItemDetails
import app.crackflix.tv.item.ItemPartsMapper
import app.crackflix.tv.item.SeriesPageMapper
import app.crackflix.tv.item.isAvailable
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.requests.search.LibraryCopies
import app.crackflix.tv.requests.search.hasFiles
import app.crackflix.tv.text.Strings
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID

/**
 * A title this profile can play.
 *
 * @property id What plays: the movie, or the episode the series goes on with.
 * @property label "Resume · 18m left", as on the page of the library.
 * @property episodes How many there are of each season, by its number. Empty when Seerr has noticed the series and knows better.
 */
internal data class PlayableTitle(val id: UUID, val label: String, val episodes: Map<Int, Int> = emptyMap())

/** Finds titles of the request server in the library. That server can be wrong about what is there and who may see it. */
internal class PlayableTitles(
	private val library: LibraryRepository,
	private val copies: LibraryCopies,
	private val parts: ItemPartsMapper,
	private val seriesPage: SeriesPageMapper,
	private val strings: Strings,
) {
	/** @return Null if the library shows this profile nothing with the same number and type that can be played. */
	suspend fun find(details: TitleDetails): PlayableTitle? {
		val names = listOfNotNull(details.title, details.originalTitle)
		val item = copies.locate(details.key, names, details.library.jellyfinItemId)?.takeIf { it.hasFiles } ?: return null
		if (item.type != BaseItemKind.SERIES) {
			val label = parts.playActions(ItemDetails(item.type, item), strings[R.string.crackflix_item_play]).firstOrNull()?.label
			return label?.let { PlayableTitle(item.id, it) }
		}
		val next = library.nextUp(item.id, limit = 1).firstOrNull() ?: firstEpisode(item.id)
		val episodes = if (details.library.status.isInLibrary) emptyMap() else episodes(item.id)
		return PlayableTitle(next?.id ?: item.id, seriesPage.playLabel(next), episodes)
	}

	private suspend fun episodes(series: UUID): Map<Int, Int> = library.items(
		GetItemsRequest(
			parentId = series,
			includeItemTypes = listOf(BaseItemKind.EPISODE),
			recursive = true,
			isMissing = false,
			enableImages = false,
			enableUserData = false,
			enableTotalRecordCount = false,
		),
	).items.mapNotNull { episode -> episode.parentIndexNumber?.let { it to episode.count } }
		.groupingBy { it.first }.fold(0) { count, (_, more) -> count + more }

	/** One file can hold several episodes. */
	private val BaseItemDto.count: Int get() = indexNumber?.let { first -> (indexNumberEnd ?: first) - first + 1 } ?: 1

	/** Where to start over in a series that was watched to its end. */
	private suspend fun firstEpisode(series: UUID): BaseItemDto? = library.items(
		GetItemsRequest(
			parentId = series,
			includeItemTypes = listOf(BaseItemKind.EPISODE),
			recursive = true,
			parentIndexNumber = 1,
			isMissing = false,
			sortBy = listOf(ItemSortBy.PARENT_INDEX_NUMBER, ItemSortBy.INDEX_NUMBER),
			enableTotalRecordCount = false,
			limit = 1,
		),
	).items.firstOrNull { it.parentIndexNumber == 1 && it.isAvailable }
}
