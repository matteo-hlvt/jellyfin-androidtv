package app.crackflix.tv.requests.section

import app.crackflix.tv.browse.ListPreferences
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import java.time.LocalDate
import kotlinx.coroutines.CoroutineScope
import org.jellyfin.androidtv.R

/** Makes the content of the tabs. */
internal class SectionLists(
	private val mapper: RequestMapper,
	private val text: MediaText,
	private val strings: Strings,
	private val preferences: ListPreferences,
	private val today: () -> LocalDate = LocalDate::now,
) {
	fun of(client: SeerrClient, tab: SeerrTab, scope: CoroutineScope): SectionList {
		val catalog = client.catalog
		val details = PillDetails(catalog, mapper)
		fun grid(type: MediaType) =
			CatalogGrid(scope, type, catalog, CatalogFilters(strings, type, today), strings, preferences, details, mapper)

		return when (tab) {
			SeerrTab.Discover -> DiscoverRows(scope, rows(client), details, mapper)
			SeerrTab.Movies -> grid(MediaType.MOVIE)
			SeerrTab.Shows -> grid(MediaType.SERIES)
			SeerrTab.Requests -> MyRequests(scope, client.requests, details, RequestCards(mapper, text, strings))
		}
	}

	private fun rows(client: SeerrClient) = with(client.catalog) {
		listOf(
			DiscoverRow("trending", strings[R.string.crackflix_requests_trending]) { trending(page = it) },
			DiscoverRow("popular-movies", strings[R.string.crackflix_requests_popular_movies]) { movies(page = it) },
			DiscoverRow("popular-shows", strings[R.string.crackflix_requests_popular_series]) { series(page = it) },
			DiscoverRow("upcoming-movies", strings[R.string.crackflix_requests_upcoming_movies]) { upcoming(MediaType.MOVIE, it) },
			DiscoverRow("upcoming-shows", strings[R.string.crackflix_requests_upcoming_series]) { upcoming(MediaType.SERIES, it) },
		)
	}
}
