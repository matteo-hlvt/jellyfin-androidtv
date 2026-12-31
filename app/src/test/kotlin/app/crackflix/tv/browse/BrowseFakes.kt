package app.crackflix.tv.browse

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.library.CatalogRepository
import app.crackflix.tv.offline
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.RecommendationDto
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/** Remembers for as long as the test runs. */
class MemoryListPreferences : ListPreferences {
	val sortings = mutableMapOf<String, String>()
	override val postersPerRow = MutableStateFlow(8)

	override fun setPostersPerRow(count: Int) {
		postersPerRow.value = count
	}

	override fun sortingOf(list: String) = sortings[list]

	override fun setSorting(list: String, sorting: String) {
		sortings[list] = sorting
	}
}

/** Answers list requests with [all], a page at a time and after a moment, like a server. */
class PagedLibrary(var all: List<BaseItemDto>) : FakeLibrary() {
	val requests = mutableListOf<GetItemsRequest>()
	var isOffline = false
	var select: (GetItemsRequest) -> List<BaseItemDto> = { all }

	override suspend fun items(request: GetItemsRequest): BaseItemDtoQueryResult {
		requests += request
		delay(10.milliseconds)
		if (isOffline) throw offline()
		val start = request.startIndex ?: 0
		val found = select(request)
		return BaseItemDtoQueryResult(found.drop(start).take(request.limit ?: found.size), found.size, start)
	}
}

class FakeCatalog : CatalogRepository {
	var genres = emptyList<BaseItemDto>()
	var studios = emptyList<BaseItemDto>()
	var recommendations = emptyList<RecommendationDto>()
	var filters = QueryFiltersLegacy()
	var people = emptyList<BaseItemDto>()

	/** Thrown instead of an answer. */
	var failure: Exception? = null

	override suspend fun genres(kind: BaseItemKind) = answer { genres }
	override suspend fun studios(kind: BaseItemKind) = answer { studios }
	override suspend fun recommendations() = answer { recommendations }
	override suspend fun filters(kind: BaseItemKind, parent: UUID?) = answer { filters }
	override suspend fun favoritePeople() = answer { people }

	private fun <T> answer(value: () -> T): T {
		failure?.let { throw it }
		return value()
	}
}
