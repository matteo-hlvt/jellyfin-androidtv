package app.crackflix.tv.browse

import app.crackflix.tv.library.CatalogRepository
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.navigation.CategoryKind
import app.crackflix.tv.navigation.LibraryKind
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.FavoritesTab
import app.crackflix.tv.ui.browse.LibraryTab
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.RowStyle
import kotlinx.coroutines.CoroutineScope
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.data.repository.ItemRepository
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.RecommendationDto
import org.jellyfin.sdk.model.api.RecommendationType
import org.jellyfin.sdk.model.api.request.GetItemsRequest

/** Decides what the browse pages list. Each source belongs to one page and ends with the scope it gets. */
class BrowseSources(
	private val library: LibraryRepository,
	private val catalog: CatalogRepository,
	private val mapper: MediaMapper,
	private val cards: BrowseCards,
	private val art: ItemArt,
	private val text: MediaText,
	private val strings: Strings,
	private val preferences: ListPreferences,
) {
	/** Number of movies or series in all libraries together. */
	suspend fun count(library: LibraryKind): Int =
		this.library.items(titles(library.item).copy(limit = 0, enableTotalRecordCount = true)).totalRecordCount

	fun of(library: LibraryKind, tab: LibraryTab, scope: CoroutineScope): BrowseSource = when (tab) {
		LibraryTab.Recommended -> recommended(library, scope)
		LibraryTab.Library -> titleList(scope, "$library", strings[library.all], titles(library.item), library)
		LibraryTab.Genres -> genres(library, scope)
		LibraryTab.Studios -> GroupList(
			scope, strings, preferences, "$library-studios",
			loadItems = { catalog.studios(library.item) },
			tile = cards::studio,
			legend = { _, order -> strings[R.string.crackflix_list_studios, order] },
		)
		LibraryTab.Collections -> GroupList(
			scope, strings, preferences, "$library-collections",
			loadItems = { this.library.items(Sorting(ListOrder.Name).applyTo(titles(BaseItemKind.BOX_SET))).items },
			tile = cards::collection,
			legend = { _, order -> strings[R.string.crackflix_list_sorted, strings[R.string.crackflix_list_collections], order] },
		)
	}

	fun of(category: Route.Category, scope: CoroutineScope): BrowseSource {
		val library = category.library
		val all = titles(library.item)
		return when (category.kind) {
			CategoryKind.Genre -> titleList(
				scope, "$library-genre", strings[R.string.crackflix_list_genre, category.name], all.copy(genreIds = listOf(category.id)), library,
				withGenres = false,
			)
			CategoryKind.Studio -> titleList(
				scope, "$library-studio", strings[R.string.crackflix_list_studio, category.name], all.copy(studioIds = listOf(category.id)), library,
			)
			CategoryKind.Library -> titleList(scope, "$library", category.name, all.copy(parentId = category.id), library)
		}
	}

	fun of(tab: FavoritesTab, scope: CoroutineScope): BrowseSource {
		val key = "favorites-$tab"
		return when (tab) {
			FavoritesTab.Movies -> favorites(scope, key, R.string.crackflix_list_favorite_movies, LibraryKind.Movies)
			FavoritesTab.Shows -> favorites(scope, key, R.string.crackflix_list_favorite_series, LibraryKind.Shows)
			FavoritesTab.Episodes -> TitleList(
				scope, library, strings, preferences,
				TitleQuery(
					key = key,
					description = strings[R.string.crackflix_list_favorite_episodes],
					request = titles(BaseItemKind.EPISODE).copy(isFavorite = true),
					orders = ListOrder.Episodes,
					filters = ListFilters(strings, BaseItemKind.EPISODE, withFavorites = false),
					hasPosters = false,
					loadFilterOptions = { catalog.filters(BaseItemKind.EPISODE) },
				),
				details = cards::episodeDetails,
				card = cards::favoriteEpisode,
			)
			FavoritesTab.People -> CardList(
				scope, strings, preferences, key,
				loadItems = catalog::favoritePeople,
				legend = { order -> strings[R.string.crackflix_list_sorted, strings[R.string.crackflix_list_favorite_people], order] },
				details = cards::personDetails,
				card = cards::favoritePerson,
			)
		}
	}

	private fun favorites(scope: CoroutineScope, key: String, description: Int, library: LibraryKind) = titleList(
		scope, key, strings[description], titles(library.item).copy(isFavorite = true), library, isFavorites = true,
	)

	@Suppress("LongParameterList")
	private fun titleList(
		scope: CoroutineScope,
		key: String,
		description: String,
		request: GetItemsRequest,
		library: LibraryKind,
		withGenres: Boolean = true,
		isFavorites: Boolean = false,
	) = TitleList(
		scope, this.library, strings, preferences,
		TitleQuery(
			key = key,
			description = description,
			request = request,
			orders = if (library == LibraryKind.Movies) ListOrder.Movies else ListOrder.Shows,
			filters = ListFilters(strings, library.item, withGenres, withFavorites = !isFavorites),
			loadFilterOptions = { catalog.filters(library.item, request.parentId) },
		),
		details = cards::details,
		card = { mapper.poster(it, withFavorite = isFavorites) },
	)

	private fun genres(library: LibraryKind, scope: CoroutineScope) = GroupList(
		scope, strings, preferences, "$library-genres",
		loadItems = { catalog.genres(library.item) },
		tile = cards::genre,
		legend = { count, order -> strings[R.string.crackflix_list_genres, strings.quantity(R.plurals.crackflix_genres, count), order] },
		sampleArt = { genre, used -> sampleOf(genre, library, used) },
	)

	/** Two posters from a genre, preferably none that another genre shows already. */
	private suspend fun sampleOf(genre: BaseItemDto, library: LibraryKind, used: Set<String>): List<Art> {
		val best = Sorting(ListOrder.Rating).applyTo(titles(library.item))
		val candidates = this.library.items(best.copy(genreIds = listOf(genre.id), limit = GenreSamples, enableTotalRecordCount = false)).items
			.map(art::poster)
			.filter { it.url != null }
		return (candidates.filter { it.url !in used } + candidates).distinct().take(2)
	}

	private fun recommended(library: LibraryKind, scope: CoroutineScope): RowList {
		val isMovies = library == LibraryKind.Movies
		val titles = titles(library.item)
		fun row(id: String, title: Int, request: GetItemsRequest) = BrowseRow(
			id, strings[title],
			detail = { strings.quantity(if (isMovies) R.plurals.crackflix_movies else R.plurals.crackflix_series, it) },
			card = mapper::poster,
		) { start, limit ->
			this.library.items(request.copy(startIndex = start, limit = limit, enableTotalRecordCount = true))
				.let { RowItems(it.items, it.totalRecordCount) }
		}

		val best = Sorting(ListOrder.Rating).applyTo(titles)
		val newest = Sorting(ListOrder.Added).applyTo(titles)
		return RowList(
			scope, strings,
			listOfNotNull(
				RowGroup.Known(next(library)),
				RowGroup.Known(
					if (isMovies) {
						row("top-rated", R.string.crackflix_row_top_unwatched, best.copy(filters = listOf(ItemFilter.IS_UNPLAYED)))
					} else {
						row("top-rated", R.string.crackflix_row_top_series, best)
					},
				),
				RowGroup.Unknown { catalog.recommendations().mapNotNull(::recommendation) }.takeIf { isMovies },
				RowGroup.Known(row("added", if (isMovies) R.string.crackflix_row_added_movies else R.string.crackflix_row_added_series, newest)),
			),
			details = cards::details,
		)
	}

	/** Movies that were started, or the next episode of every series the profile watches. */
	private fun next(library: LibraryKind): BrowseRow {
		val isMovies = library == LibraryKind.Movies
		return BrowseRow(
			"next", strings[R.string.crackflix_home_next_up], RowStyle.Landscape,
			// A full row probably has more than it shows.
			detail = { count ->
				count.takeIf { it < LibraryRepository.RowLimit }
					?.let { strings.quantity(if (isMovies) R.plurals.crackflix_movies else R.plurals.crackflix_episodes, it) }
			},
			card = mapper::landscape,
		) { _, limit ->
			RowItems(if (isMovies) this.library.resume(kinds = listOf(library.item), limit = limit) else this.library.nextUp(limit = limit))
		}
	}

	private fun recommendation(recommendation: RecommendationDto): BrowseRow? {
		val items = recommendation.items.orEmpty().ifEmpty { return null }
		val name = recommendation.baselineItemName?.takeIf { it.isNotBlank() } ?: return null
		val title = when (recommendation.recommendationType) {
			RecommendationType.SIMILAR_TO_RECENTLY_PLAYED -> R.string.crackflix_row_because_watched
			RecommendationType.SIMILAR_TO_LIKED_ITEM -> R.string.crackflix_row_because_liked
			RecommendationType.HAS_DIRECTOR_FROM_RECENTLY_PLAYED, RecommendationType.HAS_LIKED_DIRECTOR -> R.string.crackflix_row_director
			RecommendationType.HAS_ACTOR_FROM_RECENTLY_PLAYED, RecommendationType.HAS_LIKED_ACTOR -> R.string.crackflix_row_actor
		}
		var isLoaded = false
		return BrowseRow("because-${recommendation.categoryId}", strings[title, name], card = mapper::poster) { _, _ ->
			RowItems(if (isLoaded) reload(items) else items.also { isLoaded = true })
		}
	}

	/** The same titles in the same order, as they are now. */
	private suspend fun reload(items: List<BaseItemDto>): List<BaseItemDto> {
		val ids = items.map { it.id }
		val request = GetItemsRequest(ids = ids, fields = ItemRepository.browseFields, imageTypeLimit = 1, enableTotalRecordCount = false)
		return library.items(request).items.sortedBy { ids.indexOf(it.id) }
	}

	private fun titles(kind: BaseItemKind) = GetItemsRequest(
		includeItemTypes = listOf(kind),
		recursive = true,
		fields = ItemRepository.browseFields,
		imageTypeLimit = 1,
	)

	private val LibraryKind.all get() = if (this == LibraryKind.Movies) R.string.crackflix_list_movies else R.string.crackflix_list_series

	private companion object {
		/** Titles to pick the artwork of a genre from. */
		const val GenreSamples = 12
	}
}
