package app.crackflix.tv.library

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.flowWithLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.androidtv.data.repository.UserViewsRepository
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.itemsApi
import org.jellyfin.sdk.api.client.extensions.liveTvApi
import org.jellyfin.sdk.api.client.extensions.tvShowsApi
import org.jellyfin.sdk.api.client.extensions.userLibraryApi
import org.jellyfin.sdk.api.sockets.subscribe
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.LibraryChangedMessage
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.UserDataChangedMessage
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.jellyfin.sdk.model.api.request.GetLatestMediaRequest
import org.jellyfin.sdk.model.api.request.GetNextUpRequest
import org.jellyfin.sdk.model.api.request.GetRecommendedProgramsRequest
import org.jellyfin.sdk.model.api.request.GetRecordingsRequest
import org.jellyfin.sdk.model.api.request.GetResumeItemsRequest
import java.time.LocalDateTime
import java.util.UUID

/**
 * Reads from the library, always as the profile that is signed in. Functions throw an `ApiClientException` when the server cannot
 * be reached or refuses: see [Failure].
 */
interface LibraryRepository {
	/** Emits when something in the library or in what the profile watched has changed on the server. */
	val changes: Flow<Unit>

	/** The libraries this profile may see. */
	suspend fun views(): List<BaseItemDto>

	/** Items that were started and not finished, most recent first. */
	suspend fun resume(
		mediaType: MediaType = MediaType.VIDEO,
		kinds: Collection<BaseItemKind>? = null,
		limit: Int = RowLimit,
	): List<BaseItemDto>

	/** The next episode of every series being watched, or of one of them. */
	suspend fun nextUp(series: UUID? = null, limit: Int = RowLimit): List<BaseItemDto>

	/** What was added to a library lately. Several new episodes of a series count as one entry. */
	suspend fun latest(library: UUID, limit: Int = RowLimit): List<BaseItemDto>

	suspend fun recordings(limit: Int = RowLimit): List<BaseItemDto>

	/** Programs on television now that this profile might like. */
	suspend fun onNow(limit: Int = RowLimit): List<BaseItemDto>

	/** One item with everything the server knows about it. */
	suspend fun item(id: UUID): BaseItemDto

	suspend fun items(request: GetItemsRequest): BaseItemDtoQueryResult

	companion object {
		/** Items a row loads. */
		const val RowLimit = 40
	}
}

class JellyfinLibraryRepository(
	private val api: ApiClient,
	private val userViewsRepository: UserViewsRepository,
	private val userPreferences: UserPreferences,
	appLifecycle: Lifecycle,
) : LibraryRepository {
	// The socket closes while nobody listens, which is what should happen while the app is in the background.
	override val changes: Flow<Unit> = merge(
		api.webSocket.subscribe<UserDataChangedMessage>(),
		api.webSocket.subscribe<LibraryChangedMessage>(),
	).map {}.flowWithLifecycle(appLifecycle, Lifecycle.State.RESUMED)

	override suspend fun views(): List<BaseItemDto> = userViewsRepository.views.first().toList()

	override suspend fun resume(mediaType: MediaType, kinds: Collection<BaseItemKind>?, limit: Int) = io {
		itemsApi.getResumeItems(
			GetResumeItemsRequest(
				limit = limit,
				fields = ItemRepository.browseFields,
				imageTypeLimit = 1,
				enableTotalRecordCount = false,
				mediaTypes = listOf(mediaType),
				includeItemTypes = kinds,
				excludeItemTypes = setOf(BaseItemKind.AUDIO_BOOK),
			),
		).content.items
	}

	override suspend fun nextUp(series: UUID?, limit: Int) = io {
		val days = userPreferences[UserPreferences.homeNextUpMaxDays]
		tvShowsApi.getNextUp(
			GetNextUpRequest(
				seriesId = series,
				limit = limit,
				fields = ItemRepository.browseFields,
				imageTypeLimit = 1,
				enableTotalRecordCount = false,
				enableResumable = series != null,
				nextUpDateCutoff = if (series == null && days > 0) LocalDateTime.now().minusDays(days.toLong()) else null,
			),
		).content.items
	}

	override suspend fun latest(library: UUID, limit: Int) = io {
		userLibraryApi.getLatestMedia(
			GetLatestMediaRequest(
				parentId = library,
				limit = limit,
				fields = ItemRepository.browseFields,
				imageTypeLimit = 1,
				groupItems = true,
			),
		).content
	}

	override suspend fun recordings(limit: Int) = io {
		liveTvApi.getRecordings(GetRecordingsRequest(limit = limit, fields = ItemRepository.browseFields, enableImages = true)).content.items
	}

	override suspend fun onNow(limit: Int) = io {
		liveTvApi.getRecommendedPrograms(
			GetRecommendedProgramsRequest(
				isAiring = true,
				limit = limit,
				fields = ItemRepository.browseFields + ItemFields.CHANNEL_INFO,
				imageTypeLimit = 1,
			),
		).content.items
	}

	override suspend fun item(id: UUID) = io { userLibraryApi.getItem(id).content }

	override suspend fun items(request: GetItemsRequest) = io { itemsApi.getItems(request).content }

	/** The SDK decodes responses on the calling thread. */
	private suspend fun <T> io(block: suspend ApiClient.() -> T): T = withContext(Dispatchers.IO) { api.block() }
}
