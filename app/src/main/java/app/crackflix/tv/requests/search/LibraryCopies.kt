package app.crackflix.tv.requests.search

import app.crackflix.tv.item.isAvailable
import app.crackflix.tv.item.tmdbId
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.LibraryState
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.TitleKey
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/** Finds titles of the request server in the library, as far as the profile that is signed in may see them. */
class LibraryCopies(private val library: LibraryRepository) {
	/** Like [locate], for pages that can do without an answer. */
	suspend fun find(key: TitleKey, name: String, itemId: String?): BaseItemDto? = try {
		locate(key, listOf(name), itemId)
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to look for a title in the library")
		null
	}

	/**
	 * @param names what the title is called, to look for it when [itemId] leads nowhere.
	 * @param itemId the item that the request server takes for this title. It can be outdated, or hidden from this profile.
	 * @throws ApiClientException when the library does not say whether it has the title.
	 */
	suspend fun locate(key: TitleKey, names: List<String>, itemId: String?): BaseItemDto? =
		itemId?.toUUIDOrNull()?.let { item(it) }?.takeIf { it.titleKey == key }
			?: names.distinct().firstNotNullOfOrNull { name -> library.items(named(key, name)).items.firstOrNull { it.titleKey == key } }

	private fun named(key: TitleKey, name: String) = GetItemsRequest(
		searchTerm = name,
		includeItemTypes = listOf(if (key.type == MediaType.MOVIE) BaseItemKind.MOVIE else BaseItemKind.SERIES),
		recursive = true,
		limit = NameLimit,
		fields = setOf(ItemFields.PROVIDER_IDS, ItemFields.RECURSIVE_ITEM_COUNT),
		enableTotalRecordCount = false,
	)

	private suspend fun item(id: UUID): BaseItemDto? = try {
		library.item(id)
	} catch (error: ApiClientException) {
		if (Failure.of(error) == Failure.Offline) throw error
		null
	}

	private companion object {
		/** Search also finds titles that only contain the words. */
		const val NameLimit = 40
	}
}

/** Whether there is something to play. The library also lists a series that has no episodes yet. */
val BaseItemDto.hasFiles: Boolean get() = isAvailable && (type != BaseItemKind.SERIES || recursiveItemCount != 0)

/**
 * The status that is shown for a title. Seerr hears about new files late, so one that the library [hasCopy] of is there whatever Seerr
 * says. Whether a series is complete then is not known.
 */
fun LibraryState.statusOf(type: MediaType, hasCopy: Boolean): DisplayStatus = when {
	!blocklisted && (!hasCopy || !status.isRequestable) -> status
	!hasCopy -> DisplayStatus.NOT_IN_LIBRARY
	type == MediaType.MOVIE -> DisplayStatus.AVAILABLE
	else -> DisplayStatus.PARTIALLY_AVAILABLE
}

/** What the request server knows a movie or series of the library by. Null for everything else. */
val BaseItemDto.titleKey: TitleKey?
	get() {
		val type = when (type) {
			BaseItemKind.MOVIE -> MediaType.MOVIE
			BaseItemKind.SERIES -> MediaType.SERIES
			else -> return null
		}
		return tmdbId?.let { TitleKey(type, it) }
	}
