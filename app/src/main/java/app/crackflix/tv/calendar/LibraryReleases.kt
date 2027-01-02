package app.crackflix.tv.calendar

import app.crackflix.tv.item.isVirtual
import app.crackflix.tv.item.tmdbId
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.runtime
import app.crackflix.tv.text.MediaText
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.ItemFields
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import timber.log.Timber
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.UUID

/**
 * Episodes and movies of the library by the day they premiere. That includes episodes the server only knows about, if it was set up to
 * list those. Functions throw an `ApiClientException` when the server cannot be reached or refuses.
 */
internal class LibraryReleases(
	private val library: LibraryRepository,
	private val mapper: MediaMapper,
	private val art: ItemArt,
	private val text: MediaText,
	private val zone: () -> ZoneId = ZoneId::systemDefault,
) {
	/** An episode does not say what its series is on TMDB, when it is on, or what it is about. */
	private val series = HashMap<UUID, BaseItemDto>()

	/** What comes out on [days]. Releases just outside of them can be among the results. */
	suspend fun load(days: Days): List<Release> {
		// A moment can be on another day here than in UTC.
		val wide = days.widened(1)
		val items = mutableListOf<BaseItemDto>()
		do {
			val page = library.items(
				request(wide.first).copy(
					maxPremiereDate = wide.last.atTime(LastSecond).atZone(ZoneOffset.UTC).forServer(),
					startIndex = items.size,
					limit = PageSize,
				),
			).items
			items += page
		} while (page.size == PageSize && items.size < MaxItems)
		loadSeries(items)
		return items.mapNotNull(::release)
	}

	/** The first day after [day] on which something comes out. */
	suspend fun next(day: LocalDate): LocalDate? =
		library.items(request(day).copy(limit = NextItems)).items.mapNotNull { it.premiereIn(zone())?.day }.firstOrNull { it > day }

	/** Everything there is to say about [item], which takes a call of its own. */
	suspend fun details(item: BaseItemDto): ReleaseDetails {
		val complete = library.item(item.id)
		return about(complete, item.seriesId?.let(series::get)).copy(
			formats = if (complete.isVirtual) emptyList() else mapper.formats(complete),
		)
	}

	/** Without a location type the server returns items with a file and without. */
	private fun request(from: LocalDate) = GetItemsRequest(
		recursive = true,
		includeItemTypes = listOf(BaseItemKind.EPISODE, BaseItemKind.MOVIE),
		minPremiereDate = from.atStartOfDay(ZoneOffset.UTC).forServer(),
		sortBy = listOf(ItemSortBy.PREMIERE_DATE, ItemSortBy.SORT_NAME),
		sortOrder = listOf(SortOrder.ASCENDING),
		fields = listOf(ItemFields.PROVIDER_IDS),
		enableImageTypes = listOf(ImageType.PRIMARY),
		imageTypeLimit = 1,
		enableUserData = false,
		enableTotalRecordCount = false,
		collapseBoxSetItems = false,
	)

	private suspend fun loadSeries(episodes: List<BaseItemDto>) {
		val missing = episodes.mapNotNull { it.seriesId }.distinct() - series.keys
		for (ids in missing.chunked(MaxIds)) {
			try {
				val fields = listOf(ItemFields.PROVIDER_IDS, ItemFields.OVERVIEW)
				library.items(GetItemsRequest(ids = ids, fields = fields, enableUserData = false, enableImages = false))
					.items.associateByTo(series) { it.id }
			} catch (error: ApiClientException) {
				// The calendar is complete without it. It only cannot tell which episodes were requested.
				Timber.w(error, "Unable to load the series of the calendar")
				return
			}
		}
	}

	private fun release(item: BaseItemDto): Release? {
		val moment = item.premiereIn(zone()) ?: return null
		val isEpisode = item.type == BaseItemKind.EPISODE
		val series = item.seriesId?.let(series::get)
		val length = item.runtime?.let(text::duration)
		return Release(
			id = item.id.toString(),
			kind = if (isEpisode) ReleaseKind.Show else ReleaseKind.Movie,
			date = moment.day,
			title = item.seriesName?.takeIf { isEpisode } ?: item.name ?: return null,
			time = moment.time ?: series?.airTimeOn(moment.day),
			// The metadata does not say in which zone the air time of a series is, so it does not decide what is late.
			dueAt = moment.time?.let(moment.day::atTime) ?: moment.day.plusDays(1).atStartOfDay(),
			subtitle = if (isEpisode) item.code ?: item.name else length,
			art = art.poster(item),
			about = about(item, series),
			isHere = !item.isVirtual,
			item = item,
			keys = keys(item, series),
		)
	}

	private fun about(item: BaseItemDto, series: BaseItemDto?) = ReleaseDetails(
		facts = if (item.type == BaseItemKind.EPISODE) {
			listOfNotNull(item.code, item.name, item.runtime?.let(text::duration))
		} else {
			with(mapper) { listOfNotNull(item.years, item.officialRating, item.runtime?.let(text::duration), item.genresLabel) }
		},
		// Nobody has rated or described an episode that is not out yet.
		scores = mapper.scores(item).ifEmpty { series?.let(mapper::scores).orEmpty() },
		overview = item.overview?.ifBlank { null } ?: series?.overview?.ifBlank { null },
	)

	private fun keys(item: BaseItemDto, series: BaseItemDto?): Set<ReleaseKey> {
		if (item.type == BaseItemKind.MOVIE) return setOfNotNull(item.tmdbId?.let(ReleaseKey::movie))
		val id = series?.tmdbId ?: return emptySet()
		val season = item.parentIndexNumber ?: return emptySet()
		val first = item.indexNumber ?: return emptySet()
		return (first..(item.indexNumberEnd ?: first)).mapTo(HashSet()) { ReleaseKey.episode(id, season, it) }
	}

	private val BaseItemDto.code: String? get() = text.episode(parentIndexNumber, indexNumber, indexNumberEnd)

	private companion object {
		const val PageSize = 500

		/** Enough for a month of the largest libraries. */
		const val MaxItems = 2_000

		/** More than there are moments that fall on the day before. */
		const val NextItems = 20

		/** The ids are part of the address, which has a limit. */
		const val MaxIds = 100
		val LastSecond: LocalTime = LocalTime.of(23, 59, 59)
	}
}
