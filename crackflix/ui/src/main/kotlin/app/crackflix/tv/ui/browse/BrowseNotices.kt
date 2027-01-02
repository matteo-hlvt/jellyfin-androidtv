package app.crackflix.tv.ui.browse

import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind

/** Null for zero: the notice on an empty page already says so. */
@Composable
internal fun countOf(@PluralsRes noun: Int, count: Int): String? = if (count > 0) pluralStringResource(noun, count, count) else null

/** "383 items" for a library of movies, "96 series" for one of TV shows. */
@Composable
internal fun countOf(type: MediaType, count: Int): String? =
	countOf(if (type == MediaType.Series) R.plurals.crackflix_browse_series else R.plurals.crackflix_browse_items, count)

/** The notice that takes the place of [content], or null when there is something to show. [empty] is the page's own. */
@Composable
internal fun noticeFor(content: BrowseContent, isFiltered: Boolean, empty: Notice): Notice? {
	val isEmpty = when (content) {
		BrowseContent.Loading -> false
		is BrowseContent.Rows -> content.rows.none { it.cards.isNotEmpty() || it.isLoading }
		is BrowseContent.Items -> content.library.items.isEmpty()
		is BrowseContent.Tiles -> content.tiles.isEmpty()
		BrowseContent.Offline -> return Notice(
			NoticeKind.Offline,
			stringResource(R.string.crackflix_browse_offline_title),
			stringResource(R.string.crackflix_browse_offline_message),
			stringResource(R.string.crackflix_browse_retry),
		)
		is BrowseContent.Failed -> return Notice(
			NoticeKind.Error,
			stringResource(R.string.crackflix_browse_error_title),
			content.message ?: stringResource(R.string.crackflix_browse_error_message),
			stringResource(R.string.crackflix_browse_retry),
		)
	}
	return when {
		!isEmpty -> null
		isFiltered -> Notice(
			NoticeKind.NoResults,
			stringResource(R.string.crackflix_browse_no_results_title),
			stringResource(R.string.crackflix_browse_no_results_message),
			stringResource(R.string.crackflix_browse_clear_filters),
		)
		else -> empty
	}
}

@Composable
internal fun libraryNotice(tab: LibraryTab, type: MediaType, offersLibrary: Boolean): Notice = when (tab) {
	LibraryTab.Recommended -> emptyNotice(
		R.string.crackflix_browse_no_recommendations_title,
		R.string.crackflix_browse_no_recommendations_message,
		if (offersLibrary) R.string.crackflix_browse_open_library else R.string.crackflix_browse_refresh,
	)
	LibraryTab.Library -> emptyNotice(
		if (type == MediaType.Series) R.string.crackflix_browse_no_shows_title else R.string.crackflix_browse_no_movies_title,
		R.string.crackflix_browse_no_items_message,
	)
	LibraryTab.Genres -> emptyNotice(R.string.crackflix_browse_no_genres_title, R.string.crackflix_browse_no_genres_message)
	LibraryTab.Collections ->
		emptyNotice(R.string.crackflix_browse_no_collections_title, R.string.crackflix_browse_no_collections_message)
	LibraryTab.Studios -> emptyNotice(R.string.crackflix_browse_no_studios_title, R.string.crackflix_browse_no_studios_message)
}

@Composable
internal fun categoryNotice(): Notice =
	emptyNotice(R.string.crackflix_browse_no_category_title, R.string.crackflix_browse_no_category_message)

@Composable
internal fun favoritesNotice(tab: FavoritesTab): Notice = when (tab) {
	FavoritesTab.Movies -> emptyNotice(
		R.string.crackflix_browse_no_favorite_movies_title,
		R.string.crackflix_browse_no_favorite_movies_message,
		R.string.crackflix_browse_open_movies,
	)
	FavoritesTab.Shows -> emptyNotice(
		R.string.crackflix_browse_no_favorite_shows_title,
		R.string.crackflix_browse_no_favorite_shows_message,
		R.string.crackflix_browse_open_shows,
	)
	FavoritesTab.Episodes -> emptyNotice(
		R.string.crackflix_browse_no_favorite_episodes_title,
		R.string.crackflix_browse_no_favorite_episodes_message,
		R.string.crackflix_browse_open_shows,
	)
	FavoritesTab.People -> emptyNotice(
		R.string.crackflix_browse_no_favorite_people_title,
		R.string.crackflix_browse_no_favorite_people_message,
		R.string.crackflix_browse_open_movies,
	)
}

@Composable
private fun emptyNotice(@StringRes title: Int, @StringRes message: Int, @StringRes action: Int = R.string.crackflix_browse_refresh) =
	Notice(NoticeKind.Empty, stringResource(title), stringResource(message), stringResource(action))
