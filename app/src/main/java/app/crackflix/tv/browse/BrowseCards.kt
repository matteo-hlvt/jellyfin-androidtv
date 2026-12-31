package app.crackflix.tv.browse

import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.premiereDay
import app.crackflix.tv.library.runtime
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.component.TileCard
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.ThumbShape
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/** Cards and tiles that only the browse pages have, with what the pill says about them. */
class BrowseCards(
	private val library: LibraryRepository,
	private val mapper: MediaMapper,
	private val art: ItemArt,
	private val text: MediaText,
	private val strings: Strings,
) {
	/** What the pill says about a movie, series or episode once everything about it is known. */
	suspend fun details(item: BaseItemDto): Reflection = mapper.pill(library.item(item.id))

	/** An episode by its own name, as opposed to the rows of things to watch, where the name of the series comes first. */
	fun favoriteEpisode(item: BaseItemDto): MediaCard = mapper.landscape(item).copy(
		title = item.name.orEmpty(),
		meta = dotted(item.seriesName, text.episode(item.parentIndexNumber, item.indexNumber, item.indexNumberEnd)),
		favorite = true,
		reflection = episodePill(item),
	)

	suspend fun episodeDetails(item: BaseItemDto): Reflection = episodePill(library.item(item.id))

	private fun episodePill(item: BaseItemDto) = mapper.pill(item).copy(
		title = item.name.orEmpty(),
		facts = listOfNotNull(
			item.seriesName,
			text.episode(item.parentIndexNumber, item.indexNumber, item.indexNumberEnd),
			item.runtime?.let(text::duration),
			item.premiereDay?.let(text::date),
		),
	)

	fun favoritePerson(item: BaseItemDto) = MediaCard(
		id = item.id.toString(),
		title = item.name.orEmpty(),
		art = art.poster(item),
		favorite = true,
		reflection = personPill(item, emptyList()),
	)

	/** Where and when a person was born, and what the library has of them. */
	suspend fun personDetails(item: BaseItemDto): Reflection = coroutineScope {
		val person = async { library.item(item.id) }
		val titles = async { countTitles(item, null) }
		val unwatched = async { countTitles(item, ItemFilter.IS_UNPLAYED) }
		personPill(
			person.await(),
			listOfNotNull(
				titles.await().takeIf { it > 0 }?.let { strings.quantity(R.plurals.crackflix_titles, it) },
				unwatched.await().takeIf { it > 0 }?.let { strings[R.string.crackflix_count_unwatched, it] },
			).map(MetaChip::Label),
		)
	}

	private suspend fun countTitles(person: BaseItemDto, filter: ItemFilter?): Int = library.items(
		GetItemsRequest(
			personIds = listOf(person.id),
			includeItemTypes = listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES),
			filters = listOfNotNull(filter).ifEmpty { null },
			recursive = true,
			limit = 0,
			enableTotalRecordCount = true,
		),
	).totalRecordCount

	private fun personPill(item: BaseItemDto, chips: List<MetaChip>) = Reflection(
		id = item.id.toString(),
		title = item.name.orEmpty(),
		facts = listOfNotNull(
			item.premiereDay?.let { strings[R.string.crackflix_born, it.year] },
			item.productionLocations?.firstOrNull { it.isNotBlank() },
		),
		chips = chips,
		overview = item.overview,
		art = art.poster(item),
		artShape = ThumbShape.Circle,
	)

	fun genre(item: BaseItemDto) = TileCard(item.id.toString(), item.name.orEmpty(), item.titleCount?.let(text::items))

	fun collection(item: BaseItemDto): TileCard {
		val landscape = art.landscape(item)
		return TileCard(
			id = item.id.toString(),
			title = item.name.orEmpty(),
			detail = item.childCount?.takeIf { it > 0 }?.let(text::items),
			art = listOf(if (landscape.url != null) landscape else art.poster(item)),
		)
	}

	fun studio(item: BaseItemDto) = TileCard(item.id.toString(), item.name.orEmpty(), logo = art.studioLogo(item))

	/** Titles of a genre or studio. Which of the counts the server fills in depends on its version. */
	private val BaseItemDto.titleCount: Int?
		get() = listOfNotNull(childCount, movieCount, seriesCount).maxOrNull()?.takeIf { it > 0 }
}
