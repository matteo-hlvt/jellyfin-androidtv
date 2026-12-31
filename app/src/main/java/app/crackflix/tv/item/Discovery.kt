package app.crackflix.tv.item

import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.requests.title.isInLibrary
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import kotlinx.coroutines.flow.Flow
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind

/**
 * What the request server adds to a page of the library.
 *
 * @property titles cards of titles that go with the item.
 * @property hasMoreSeasons Whether seasons of the series can be requested.
 */
data class DiscoverPart(val titles: List<MediaCard> = emptyList(), val hasMoreSeasons: Boolean = false) {
	/** The last row of a page. It is not shown while it is empty. */
	fun row(strings: Strings) = MediaRow(
		id = ItemRow.Discover,
		title = strings[R.string.crackflix_request_title_discover],
		detail = strings[R.string.crackflix_request_title_from_tmdb],
		cards = titles,
	)
}

/**
 * Looks on the request server for titles that go with an item of the library. It is an extra: without a connection there is nothing,
 * and nobody hears about it.
 */
internal class Discovery(
	private val server: RequestServer,
	private val access: QuietRequestAccess,
	private val mapper: RequestMapper,
) {
	/** Something was requested or taken back, so the cards may be out of date. */
	val changes: Flow<Unit> get() = server.changes

	/** Null when the server did not answer, which takes nothing away from a page. */
	suspend fun load(details: ItemDetails): DiscoverPart? {
		val item = details.item
		val number = item?.tmdbId ?: return DiscoverPart()
		val client = server.client ?: return DiscoverPart()
		if (!access.isReady()) {
			val state = client.state.value
			return if (state is SeerrState.Linked || state is SeerrState.Unavailable) null else DiscoverPart()
		}
		return when (item.type) {
			BaseItemKind.MOVIE -> recommendations(client, TitleKey(MediaType.MOVIE, number))?.let { DiscoverPart(it) }
			BaseItemKind.PERSON -> credits(client, number, details.person)?.let { DiscoverPart(it) }
			BaseItemKind.SERIES -> {
				val key = TitleKey(MediaType.SERIES, number)
				val titles = recommendations(client, key) ?: return null
				DiscoverPart(titles, hasMoreSeasons(client, key))
			}

			else -> DiscoverPart()
		}
	}

	private suspend fun recommendations(client: SeerrClient, key: TitleKey): List<MediaCard>? =
		client.catalog.recommendations(key).orPause()?.items?.filter { it.key != key }?.cards()

	/** The best known titles of a person that are not in the library. */
	private suspend fun credits(client: SeerrClient, number: Int, page: PersonPart?): List<MediaCard>? {
		val details = client.catalog.person(number).orPause() ?: return null
		// Seerr can be behind with what is in the library.
		val known = page?.run { movies.items.keys(MediaType.MOVIE) + shows.items.keys(MediaType.SERIES) }.orEmpty()
		return (details.cast + details.crew).map { it.title }
			.filter { it.status != DisplayStatus.AVAILABLE && it.status != DisplayStatus.PARTIALLY_AVAILABLE && it.key !in known }
			.sortedByDescending { it.voteCount ?: 0 }
			.cards()
	}

	private suspend fun hasMoreSeasons(client: SeerrClient, key: TitleKey): Boolean {
		val state = client.state.value as? SeerrState.Linked ?: return false
		if (!state.account.permissions.mayRequest(key.type, is4k = false)) return false
		val series = client.catalog.series(key.tmdbId).orPause() ?: return false
		// As long as Seerr has not noticed the series, it takes all of it for missing.
		return series.library.status.isInLibrary && series.requestableSeasons().any { it.number > 0 }
	}

	/** The pages that follow should not wait for a server that is away. */
	private fun <T> SeerrResult<T>.orPause(): T? {
		if (this is SeerrResult.Failure && failure.requestProblem == RequestProblem.Offline) access.pause()
		return getOrNull()
	}

	private fun List<BaseItemDto>.keys(type: MediaType) = mapNotNullTo(HashSet()) { item -> item.tmdbId?.let { TitleKey(type, it) } }

	private fun List<SeerrTitle>.cards() = distinctBy { it.key }.take(MaxTitles).map(mapper::card)

	private companion object {
		const val MaxTitles = 40
	}
}
