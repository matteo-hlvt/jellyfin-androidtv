package app.crackflix.tv.item

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.libraryApi
import org.jellyfin.sdk.api.client.extensions.mediaInfoApi
import org.jellyfin.sdk.api.client.extensions.playlistsApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CreatePlaylistDto
import org.jellyfin.sdk.model.api.DeviceProfile
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.UserDto
import java.time.Instant
import java.util.UUID

/** What only the detail pages ask of the server. Functions throw an `ApiClientException` when it cannot be reached or refuses. */
interface ItemPageRepository {
	/** The seasons of a series, specials included, in the order of the server. */
	suspend fun seasons(series: UUID): List<BaseItemDto>

	/** The episodes of a season. Those that are missing or still to air are among them when the profile wants to see those. */
	suspend fun episodes(series: UUID, season: UUID): List<BaseItemDto>

	/** The episode before [episode], the episode itself and the one after it, also across seasons. */
	suspend fun neighbours(series: UUID, episode: UUID): List<BaseItemDto>

	suspend fun similar(item: UUID): List<BaseItemDto>

	/** Trailers that are part of the library. */
	suspend fun trailers(item: UUID): List<BaseItemDto>

	/** Deleted scenes, interviews and whatever else belongs to a title. */
	suspend fun extras(item: UUID): List<BaseItemDto>

	/** Name of the library [item] is in. */
	suspend fun libraryOf(item: UUID): String?

	/** How this device would play the file [source] of [item], as the server sees it. Null when it cannot be played. */
	suspend fun playMethod(item: UUID, source: String): PlayMethod?

	/** The playlists this profile may add videos to. */
	suspend fun playlists(): List<BaseItemDto>

	/** Adds [item] to a playlist. For a series or collection that means everything in it. */
	suspend fun addToPlaylist(playlist: UUID, item: UUID)

	/** Creates a playlist only this profile sees, with [item] in it. */
	suspend fun createPlaylist(name: String, item: UUID)

	/** Removes [item] and its files from the server. */
	suspend fun delete(item: UUID)
}

class JellyfinItemPageRepository(
	private val api: ApiClient,
	private val dataRefreshService: DataRefreshService,
	private val user: () -> UserDto?,
	private val deviceProfile: () -> DeviceProfile,
) : ItemPageRepository {
	override suspend fun seasons(series: UUID) = io {
		tvShowsApi.getSeasons(seriesId = series, fields = setOf(ItemFields.CHILD_COUNT), imageTypeLimit = 1).content.items
	}

	override suspend fun episodes(series: UUID, season: UUID) = io {
		tvShowsApi.getEpisodes(seriesId = series, seasonId = season, fields = EpisodeFields, imageTypeLimit = 1).content.items
	}

	override suspend fun neighbours(series: UUID, episode: UUID) = io {
		tvShowsApi.getEpisodes(seriesId = series, adjacentTo = episode, imageTypeLimit = 1).content.items
	}

	override suspend fun similar(item: UUID) = io {
		libraryApi.getSimilarItems(itemId = item, limit = SimilarLimit, fields = ItemRepository.browseFields).content.items
	}

	override suspend fun trailers(item: UUID) = io { userLibraryApi.getLocalTrailers(item).content }

	override suspend fun extras(item: UUID) = io { userLibraryApi.getSpecialFeatures(item).content }

	override suspend fun libraryOf(item: UUID) = io {
		libraryApi.getAncestors(item).content.firstOrNull { it.type == BaseItemKind.COLLECTION_FOLDER }?.name
	}

	override suspend fun playMethod(item: UUID, source: String) = io {
		val request = PlaybackInfoDto(
			mediaSourceId = source,
			deviceProfile = deviceProfile(),
			enableDirectPlay = true,
			enableDirectStream = true,
			allowVideoStreamCopy = true,
			allowAudioStreamCopy = true,
			autoOpenLiveStream = false,
		)
		val answer = mediaInfoApi.getPostedPlaybackInfo(item, request).content.mediaSources.firstOrNull { it.id == source }
		when {
			answer == null -> null
			answer.supportsDirectPlay -> PlayMethod.DIRECT_PLAY
			answer.supportsDirectStream -> PlayMethod.DIRECT_STREAM
			answer.supportsTranscoding -> PlayMethod.TRANSCODE
			else -> null
		}
	}

	override suspend fun playlists(): List<BaseItemDto> {
		val user = user()?.id ?: return emptyList()
		val playlists = io {
			itemsApi.getItems(
				includeItemTypes = setOf(BaseItemKind.PLAYLIST),
				recursive = true,
				fields = setOf(ItemFields.CHILD_COUNT),
				sortBy = setOf(ItemSortBy.SORT_NAME),
				enableTotalRecordCount = false,
			).content.items
		}
		// The list has every playlist the profile can see. Whether it may change one has to be asked for each of them.
		return coroutineScope {
			playlists.filter { it.mediaType != MediaType.AUDIO }.map { async { it.takeIf { mayEdit(it.id, user) } } }.awaitAll().filterNotNull()
		}
	}

	/** The server answers with an error for playlists of others that were not shared with [user]. */
	private suspend fun mayEdit(playlist: UUID, user: UUID): Boolean = try {
		io { playlistsApi.getPlaylistUser(playlist, user).content.canEdit }
	} catch (_: InvalidStatusException) {
		false
	}

	override suspend fun addToPlaylist(playlist: UUID, item: UUID) = io { playlistsApi.addItemToPlaylist(playlist, setOf(item)).content }

	override suspend fun createPlaylist(name: String, item: UUID) {
		io {
			playlistsApi.createPlaylist(
				CreatePlaylistDto(
					name = name,
					ids = listOf(item),
					userId = user()?.id,
					mediaType = MediaType.VIDEO,
					users = emptyList(),
					isPublic = false,
				),
			)
		}
	}

	override suspend fun delete(item: UUID) {
		io { libraryApi.deleteItem(item) }
		dataRefreshService.lastDeletedItemId = item
		dataRefreshService.lastLibraryChange = Instant.now()
	}

	/** The SDK decodes responses on the calling thread. */
	private suspend fun <T> io(block: suspend ApiClient.() -> T): T = withContext(Dispatchers.IO) { api.block() }

	private companion object {
		const val SimilarLimit = 20

		val EpisodeFields = setOf(ItemFields.OVERVIEW, ItemFields.PRIMARY_IMAGE_ASPECT_RATIO)
	}
}
