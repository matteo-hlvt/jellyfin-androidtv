package app.crackflix.tv.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.navigation.CategoryKind
import app.crackflix.tv.navigation.LibraryKind
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.CategoryState
import app.crackflix.tv.ui.browse.FavoritesState
import app.crackflix.tv.ui.browse.FavoritesTab
import app.crackflix.tv.ui.browse.LibraryState
import app.crackflix.tv.ui.browse.LibraryTab
import app.crackflix.tv.ui.model.MediaType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber

/** A page with one or more lists to browse. */
abstract class BrowseViewModel<T : Any>(
	loaders: PageLoaderFactory,
	preferences: ListPreferences,
	strings: Strings,
	first: T,
	sourceOf: (T, CoroutineScope) -> BrowseSource,
) : ViewModel() {
	val tabs = BrowseTabs(viewModelScope, loaders, preferences, strings, first) { tab -> sourceOf(tab, viewModelScope) }

	open fun onShow() = tabs.onShow()

	fun onHide() = tabs.onHide()

	protected fun <S> Flow<S>.asState(initial: S): StateFlow<S> = stateIn(viewModelScope, SharingStarted.Eagerly, initial)
}

/** All movies or all series. */
class LibraryViewModel(
	val library: LibraryKind,
	tab: LibraryTab?,
	private val sources: BrowseSources,
	loaders: PageLoaderFactory,
	preferences: ListPreferences,
	strings: Strings,
) : BrowseViewModel<LibraryTab>(
	loaders,
	preferences,
	strings,
	tab ?: LibraryTab.Recommended,
	{ of, scope -> sources.of(library, of, scope) },
) {
	private val itemCount = MutableStateFlow<Int?>(null)
	private val title = strings[if (library == LibraryKind.Movies) R.string.crackflix_movies_title else R.string.crackflix_shows_title]

	val state = combine(tabs.content, itemCount) { (tab, listing), count ->
		LibraryState(title, library.mediaType, library.tabs, tab, listing, count)
	}.asState(LibraryState(title, library.mediaType, library.tabs, tab ?: LibraryTab.Recommended))

	override fun onShow() {
		super.onShow()
		viewModelScope.launch {
			try {
				itemCount.value = sources.count(library)
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to count the titles in the library")
			}
		}
	}
}

/** The movies or series of one genre, studio or library. */
class CategoryViewModel(
	val category: Route.Category,
	sources: BrowseSources,
	loaders: PageLoaderFactory,
	preferences: ListPreferences,
	strings: Strings,
) : BrowseViewModel<Unit>(loaders, preferences, strings, Unit, { _, scope -> sources.of(category, scope) }) {
	private val initial = CategoryState(
		title = when {
			category.kind != CategoryKind.Genre -> category.name
			category.library == LibraryKind.Movies -> strings[R.string.crackflix_genre_movies, category.name]
			else -> strings[R.string.crackflix_genre_series, category.name]
		},
		type = category.library.mediaType,
		tabs = category.library.tabs,
		parentTab = when (category.kind) {
			CategoryKind.Genre -> LibraryTab.Genres
			CategoryKind.Studio -> LibraryTab.Studios.takeIf { it in category.library.tabs }
			CategoryKind.Library -> LibraryTab.Library
		},
	)

	val state = tabs.content.map { (_, listing) -> initial.copy(listing = listing) }.asState(initial)
}

/** What the profile marked with a heart. */
class FavoritesViewModel(
	sources: BrowseSources,
	loaders: PageLoaderFactory,
	preferences: ListPreferences,
	strings: Strings,
) : BrowseViewModel<FavoritesTab>(loaders, preferences, strings, FavoritesTab.Movies, sources::of) {
	val state = tabs.content.map { (tab, listing) -> FavoritesState(tab, listing) }.asState(FavoritesState())
}

val LibraryKind.tabs: List<LibraryTab>
	get() = listOf(
		LibraryTab.Recommended,
		LibraryTab.Library,
		LibraryTab.Genres,
		if (this == LibraryKind.Movies) LibraryTab.Collections else LibraryTab.Studios,
	)

private val LibraryKind.mediaType get() = if (this == LibraryKind.Movies) MediaType.Movie else MediaType.Series
