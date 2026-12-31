package app.crackflix.tv.library

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.filterApi
import org.jellyfin.sdk.api.client.extensions.genresApi
import org.jellyfin.sdk.api.client.extensions.moviesApi
import org.jellyfin.sdk.api.client.extensions.personsApi
import org.jellyfin.sdk.api.client.extensions.studiosApi
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.RecommendationDto
import org.jellyfin.sdk.model.api.request.GetGenresRequest
import org.jellyfin.sdk.model.api.request.GetPersonsRequest
import org.jellyfin.sdk.model.api.request.GetStudiosRequest
import java.util.UUID

/**
 * Finds the groups the library can be explored by. Works for the profile that is signed in. Functions throw an `ApiClientException`,
 * like those of [LibraryRepository].
 */
interface CatalogRepository {
	/** The genres of all movies or all series by name, with the number of titles in each. */
	suspend fun genres(kind: BaseItemKind): List<BaseItemDto>

	/** The networks and studios of all movies or all series by name, with the number of titles of each. */
	suspend fun studios(kind: BaseItemKind): List<BaseItemDto>

	/** Rows of movies the profile might like, each with the reason why. */
	suspend fun recommendations(): List<RecommendationDto>

	/** Genres, years and age ratings that occur among the titles of one library or collection, or of all of them. */
	suspend fun filters(kind: BaseItemKind, parent: UUID? = null): QueryFiltersLegacy

	/** The people this profile marked as a favorite. */
	suspend fun favoritePeople(): List<BaseItemDto>
}

class JellyfinCatalogRepository(private val api: ApiClient) : CatalogRepository {
	override suspend fun genres(kind: BaseItemKind) = io {
		genresApi.getGenres(
			// The server only counts titles when it knows which kind to count.
			GetGenresRequest(includeItemTypes = listOf(kind), sortBy = listOf(ItemSortBy.SORT_NAME), enableTotalRecordCount = false),
		).content.items
	}

	override suspend fun studios(kind: BaseItemKind) = io {
		studiosApi.getStudios(
			GetStudiosRequest(includeItemTypes = listOf(kind), enableUserData = false, enableTotalRecordCount = false),
		).content.items
	}

	override suspend fun recommendations() = io {
		moviesApi.getMovieRecommendations(
			fields = ItemRepository.browseFields,
			categoryLimit = MaxRecommendations,
			itemLimit = RecommendedMovies,
		).content
	}

	override suspend fun filters(kind: BaseItemKind, parent: UUID?) = io {
		filterApi.getQueryFiltersLegacy(parentId = parent, includeItemTypes = listOf(kind)).content
	}

	override suspend fun favoritePeople() = io {
		personsApi.getPersons(GetPersonsRequest(isFavorite = true, fields = ItemRepository.browseFields)).content.items
	}

	/** The SDK decodes responses on the calling thread. */
	private suspend fun <T> io(block: suspend ApiClient.() -> T): T = withContext(Dispatchers.IO) { api.block() }

	private companion object {
		const val MaxRecommendations = 6
		const val RecommendedMovies = 20
	}
}
