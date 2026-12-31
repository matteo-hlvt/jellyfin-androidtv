package app.crackflix.tv.navigation

import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType

/** What opening an item leads to. */
sealed interface Opening {
	/** One of our own pages. */
	data class Page(val route: Route) : Opening

	/** A screen of the original client, for everything this app has no page of its own for: music, photos, live TV and folders. */
	data class Original(val destination: Destination.Fragment) : Opening

	/** Items without a page, which start playing. */
	data object Play : Opening
}

fun openingOf(item: BaseItemDto): Opening = when (item.type) {
	BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.EPISODE, BaseItemKind.PERSON, BaseItemKind.BOX_SET ->
		Opening.Page(Route.Item(item.id, item.type))

	BaseItemKind.SEASON -> when (val series = item.seriesId) {
		null -> folder(item)
		else -> Opening.Page(Route.Item(series, BaseItemKind.SERIES, season = item.id))
	}

	BaseItemKind.USER_VIEW, BaseItemKind.COLLECTION_FOLDER -> when (item.collectionType) {
		CollectionType.MOVIES -> library(item, LibraryKind.Movies)
		CollectionType.TVSHOWS -> library(item, LibraryKind.Shows)
		CollectionType.MUSIC, CollectionType.LIVETV -> Opening.Original(Destinations.librarySmartScreen(item))
		else -> folder(item)
	}

	BaseItemKind.MUSIC_ALBUM, BaseItemKind.PLAYLIST -> Opening.Original(Destinations.itemList(item.id))
	BaseItemKind.MUSIC_ARTIST -> Opening.Original(Destinations.originalItemDetails(item.id))
	BaseItemKind.PHOTO -> Opening.Original(Destinations.photoPlayer(item.id, autoPlay = false, albumSortBy = null, albumSortOrder = null))
	BaseItemKind.AUDIO, BaseItemKind.TV_CHANNEL -> Opening.Play

	BaseItemKind.PROGRAM -> when (val channel = item.channelId) {
		null -> Opening.Original(Destinations.originalItemDetails(item.id))
		else -> Opening.Original(Destinations.channelDetails(item.id, channel, item))
	}

	else -> if (item.isFolder == true) folder(item) else Opening.Original(Destinations.originalItemDetails(item.id))
}

private fun library(item: BaseItemDto, library: LibraryKind) =
	Opening.Page(Route.Category(library, CategoryKind.Library, item.id, item.name.orEmpty()))

/** The original grid stores its view settings under this id and does not open without one. */
private fun folder(item: BaseItemDto) = Opening.Original(
	Destinations.libraryBrowser(if (item.displayPreferencesId != null) item else item.copy(displayPreferencesId = item.id.toString())),
)
