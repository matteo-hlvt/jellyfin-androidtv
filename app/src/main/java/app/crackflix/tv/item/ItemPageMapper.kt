package app.crackflix.tv.item

import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.premiereDay
import app.crackflix.tv.library.remaining
import app.crackflix.tv.library.runtime
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.detail.CollectionDetailState
import app.crackflix.tv.ui.detail.DetailLayout
import app.crackflix.tv.ui.detail.EpisodeDetailState
import app.crackflix.tv.ui.detail.MovieDetailState
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.TitleInfo
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.PersonKind
import kotlin.time.Duration.Companion.ZERO

/** Turns what is known about an item into its page. */
class ItemPageMapper(
	private val mapper: MediaMapper,
	private val art: ItemArt,
	private val parts: ItemPartsMapper,
	private val versions: VersionMapper,
	private val seriesPage: SeriesPageMapper,
	private val personPage: PersonPageMapper,
	private val itemText: ItemText,
	private val text: MediaText,
	private val strings: Strings,
) {
	fun page(details: ItemDetails): ItemPage {
		val item = details.current
		val breadcrumb = breadcrumb(details)
		if (details.problem != null) return ItemPage.Problem(details.problem, breadcrumb)
		return item?.let { page(details, it, breadcrumb) } ?: ItemPage.Loading(layoutOf(details.kind), breadcrumb)
	}

	/** Null while something is missing that the page cannot begin without. */
	private fun page(details: ItemDetails, item: BaseItemDto, breadcrumb: List<String>): ItemPage? = when (details.kind) {
		BaseItemKind.SERIES -> if (details.series.isNextKnown) ItemPage.Series(seriesPage.page(details, item, breadcrumb)) else null
		BaseItemKind.EPISODE -> ItemPage.Episode(episode(details, item, breadcrumb))
		BaseItemKind.PERSON -> details.person?.let { ItemPage.Person(personPage.page(item, it, breadcrumb, details.discover.row(strings))) }
		BaseItemKind.BOX_SET -> details.titles?.let { ItemPage.Collection(collection(details, item, it, breadcrumb)) }
		else -> ItemPage.Movie(movie(details, item, breadcrumb))
	}

	private fun layoutOf(kind: BaseItemKind?) = when (kind) {
		BaseItemKind.SERIES, BaseItemKind.SEASON -> DetailLayout.Series
		BaseItemKind.EPISODE -> DetailLayout.Episode
		BaseItemKind.PERSON -> DetailLayout.Person
		else -> DetailLayout.Movie
	}

	private fun breadcrumb(details: ItemDetails): List<String> {
		val item = details.item
		return when (details.kind) {
			BaseItemKind.MOVIE -> listOfNotNull(strings[R.string.crackflix_item_movies], item?.name)
			BaseItemKind.SERIES, BaseItemKind.SEASON -> listOfNotNull(strings[R.string.crackflix_item_shows], item?.name)
			BaseItemKind.EPISODE -> listOfNotNull(
				strings[R.string.crackflix_item_shows],
				item?.seriesName,
				item?.let(itemText::season),
				item?.indexNumber?.let { strings[R.string.crackflix_item_episode, it] },
			)
			BaseItemKind.PERSON -> listOfNotNull(strings[R.string.crackflix_item_people], item?.name)
			BaseItemKind.BOX_SET -> listOfNotNull(strings[R.string.crackflix_item_collections], item?.name)
			else -> emptyList()
		}
	}

	private fun movie(details: ItemDetails, item: BaseItemDto, breadcrumb: List<String>): MovieDetailState {
		val shown = details.shown ?: item
		val menu = parts.versionsOption(details)
		return MovieDetailState(
			breadcrumb = breadcrumb,
			info = TitleInfo(
				title = item.name.orEmpty(),
				logo = art.logo(item),
				poster = art.poster(item),
				backdrop = art.backdrop(item),
				facts = with(mapper) {
					listOfNotNull(item.years, item.officialRating, shown.runtime?.let(text::duration), item.genresLabel, endsAt(details))
				},
				chips = mapper.scores(item) + mapper.formats(shown),
				tagline = item.taglines?.firstOrNull { it.isNotBlank() },
				overview = item.overview,
			),
			actions = parts.playActions(details, strings[R.string.crackflix_item_play]) +
				listOfNotNull(parts.trailer(details)) +
				parts.stateActions(item) +
				parts.moreActions(details, menu),
			version = versions.panel(details),
			rows = listOf(parts.cast(item.people), parts.extras(details), parts.similar(details), details.discover.row(strings)),
			sheets = parts.sheets(details, menu),
			visit = details.visit,
		)
	}

	private fun episode(details: ItemDetails, item: BaseItemDto, breadcrumb: List<String>): EpisodeDetailState {
		val part = details.episode
		val shown = details.shown ?: item
		val season = itemText.season(item)
		val menu = listOfNotNull(
			part.next?.let { neighbour(ItemAction.NextEpisode, R.string.crackflix_item_next, it).copy(icon = CrackflixIcons.SkipForward) },
			part.previous?.let { neighbour(ItemAction.PreviousEpisode, R.string.crackflix_item_previous, it).copy(icon = CrackflixIcons.SkipBack) },
			Option(ItemAction.Series, strings[R.string.crackflix_item_go_to_series], icon = CrackflixIcons.Tv).takeIf { item.seriesId != null },
			season?.takeIf { item.seriesId != null && item.seasonId != null }
				?.let { Option(ItemAction.Season, strings[R.string.crackflix_item_go_to_season, it], icon = CrackflixIcons.ListVideo) },
		) + parts.versionsOption(details)
		return EpisodeDetailState(
			breadcrumb = breadcrumb,
			series = item.seriesName.orEmpty(),
			info = TitleInfo(
				title = item.name.orEmpty(),
				logo = art.logo(item) ?: part.series?.let(art::logo),
				backdrop = art.backdrop(item) ?: part.series?.let(art::backdrop),
				facts = listOfNotNull(
					text.episode(item.parentIndexNumber, item.indexNumber, item.indexNumberEnd),
					item.premiereDay?.let(text::date),
					shown.runtime?.let(text::duration),
					endsAt(details),
				),
				chips = mapper.scores(item) + mapper.formats(shown) + listOfNotNull(
					(item.officialRating ?: part.series?.officialRating)?.let { MetaChip.Label(it) },
					parts.unavailable(item)?.let { MetaChip.Label(it) },
				),
				overview = item.overview,
			),
			actions = parts.playActions(details, strings[R.string.crackflix_item_play_episode]) +
				parts.stateActions(item, withLabel = true) +
				parts.moreActions(details, menu),
			version = versions.panel(details),
			rows = episodeRows(item, part, season),
			sheets = parts.sheets(details, menu),
			visit = details.visit,
		)
	}

	/** Regulars are part of the series on some servers and of every episode on others. */
	private fun episodeRows(item: BaseItemDto, part: EpisodePart, season: String?): List<MediaRow> {
		val (guests, others) = item.people.orEmpty().partition { it.type == PersonKind.GUEST_STAR }
		val regulars = part.series?.people.orEmpty().takeIf { others.none { it.type == PersonKind.ACTOR } }.orEmpty()
		// The next episodes come first: that is where people go from here.
		val (before, after) = part.season.filter { it.id != item.id }.partition { (it.indexNumber ?: 0) < (item.indexNumber ?: 0) }
		return listOf(
			parts.cast(regulars + others).let { if (regulars.isEmpty()) it else it.copy(detail = strings[R.string.crackflix_item_cast_regulars]) },
			parts.cast(guests).copy(
				id = ItemRow.Guests,
				title = strings[R.string.crackflix_item_guests],
				detail = strings[R.string.crackflix_item_guests_detail],
			),
			MediaRow(
				id = ItemRow.Season,
				title = strings[R.string.crackflix_item_more_from, season.orEmpty()],
				style = RowStyle.Episode,
				cards = (after + before).map { episode ->
					mapper.landscape(episode).copy(
						title = episode.name.orEmpty(),
						meta = dotted(
							itemText.shortNumber(episode),
							parts.unavailable(episode) ?: episode.remaining?.let(text::timeLeft) ?: episode.runtime?.let(text::duration),
						),
						playable = false,
					)
				},
			),
		)
	}

	private fun neighbour(id: String, label: Int, episode: BaseItemDto) =
		Option(id, strings[label], detail = dotted(itemText.number(episode), episode.name))

	private fun collection(
		details: ItemDetails,
		item: BaseItemDto,
		titles: List<BaseItemDto>,
		breadcrumb: List<String>,
	): CollectionDetailState {
		val movies = titles.filter { it.type == BaseItemKind.MOVIE }
		val shows = titles.filter { it.type == BaseItemKind.SERIES }
		val others = titles - movies.toSet() - shows.toSet()
		val movieCount = movies.size.takeIf { it > 0 }?.let { strings.quantity(R.plurals.crackflix_item_movie_count, it) }
		val showCount = shows.size.takeIf { it > 0 }?.let { strings.quantity(R.plurals.crackflix_item_show_count, it) }
		val length = movies.fold(ZERO) { sum, movie -> sum + (movie.runtime ?: ZERO) }
		val years = titles.mapNotNull { it.productionYear }
		val canPlay = titles.isNotEmpty()
		return CollectionDetailState(
			breadcrumb = breadcrumb,
			info = TitleInfo(
				title = item.name.orEmpty(),
				logo = art.logo(item),
				poster = art.poster(item),
				backdrop = art.backdrop(item) ?: titles.firstNotNullOfOrNull(art::backdrop),
				facts = listOfNotNull(
					dotted(movieCount, showCount),
					years.minOrNull()?.let { first -> years.max().let { last -> if (last > first) "$first–$last" else "$first" } },
					item.officialRating,
					with(mapper) { item.genresLabel },
				),
				chips = mapper.scores(item),
				tagline = item.taglines?.firstOrNull { it.isNotBlank() },
				overview = item.overview,
			),
			actions = listOfNotNull(
				parts.primary(strings[R.string.crackflix_item_play_all]),
				DetailAction(ItemAction.Shuffle, strings[R.string.crackflix_item_shuffle], CrackflixIcons.Shuffle, DetailAction.Style.Secondary),
			).filter { canPlay } + parts.stateActions(item) + parts.moreActions(details, emptyList(), canCollect = canPlay),
			facts = listOfNotNull(
				movies.size.takeIf { it > 0 }?.let { Fact(strings[R.string.crackflix_item_movies], "$it", CrackflixIcons.Film) },
				shows.size.takeIf { it > 0 }?.let { Fact(strings[R.string.crackflix_item_shows], "$it", CrackflixIcons.Tv) },
				// Nobody can say how long a series is.
				length.takeIf { it > ZERO && shows.isEmpty() }
					?.let { Fact(strings[R.string.crackflix_item_total_length], text.duration(it), CrackflixIcons.Clock) },
			),
			watched = titles.takeIf { canPlay }?.run { count { it.userData?.played == true } / size.toFloat() },
			rows = listOf(
				titleRow(ItemRow.Movies, R.string.crackflix_item_movies, movies),
				titleRow(ItemRow.Shows, R.string.crackflix_item_shows, shows),
				titleRow(ItemRow.Others, R.string.crackflix_item_other_titles, others),
			),
			sheets = parts.sheets(details, emptyList(), canCollect = canPlay),
			visit = details.visit,
		)
	}

	private fun titleRow(id: String, title: Int, titles: List<BaseItemDto>) =
		MediaRow(id, strings[title], strings[R.string.crackflix_item_in_collection], cards = titles.map { mapper.poster(it) })

	/** When the item would be over if it started now. */
	private fun endsAt(details: ItemDetails): String? {
		val shown = details.shown?.takeIf { it.isAvailable } ?: return null
		return (details.remaining ?: shown.runtime)?.let(text::endsAt)
	}
}
