package app.crackflix.tv.item

import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.notice
import app.crackflix.tv.library.progress
import app.crackflix.tv.library.remaining
import app.crackflix.tv.library.runtime
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.detail.SeriesDetailState
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.EpisodeCard
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Season
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.ChipTone
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.api.PersonKind
import java.util.Locale

/** The page of a series: what to watch next, and its seasons. */
class SeriesPageMapper(
	private val mapper: MediaMapper,
	private val art: ItemArt,
	private val parts: ItemPartsMapper,
	private val itemText: ItemText,
	private val text: MediaText,
	private val strings: Strings,
) {
	fun page(details: ItemDetails, item: BaseItemDto, breadcrumb: List<String>): SeriesDetailState {
		val part = details.series
		val total = item.recursiveItemCount?.takeIf { it > 0 }
		val watched = total?.let { count -> item.userData?.unplayedItemCount?.let { (count - it).coerceIn(0, count) } }
		val canPlay = item.isAvailable && item.recursiveItemCount != 0
		val shuffle = Option(ItemAction.Shuffle, strings[R.string.crackflix_item_shuffle], icon = CrackflixIcons.Shuffle)
		val more = Option(ItemAction.MoreSeasons, strings[R.string.crackflix_request_title_more_seasons], icon = CrackflixIcons.Download)
		val menu = listOfNotNull(shuffle.takeIf { canPlay }, more.takeIf { details.discover.hasMoreSeasons })
		return SeriesDetailState(
			breadcrumb = breadcrumb,
			info = TitleInfo(
				title = item.name.orEmpty(),
				logo = art.logo(item),
				poster = art.poster(item),
				backdrop = art.backdrop(item),
				facts = listOfNotNull(
					with(mapper) { item.years },
					item.officialRating,
					dotted(seasonCount(item, part)?.let(text::seasons), total?.let(text::episodes)),
					with(mapper) { item.genresLabel },
				),
				chips = mapper.scores(item) + listOfNotNull(resumeChip(details)),
				tagline = item.taglines?.firstOrNull { it.isNotBlank() },
				overview = item.overview,
			),
			actions = playActions(details).filter { canPlay } +
				listOfNotNull(parts.trailer(details)) +
				parts.stateActions(item) +
				parts.moreActions(details, menu, canCollect = canPlay),
			facts = facts(item, watched, total),
			watched = watched?.let { it / total.toFloat() },
			seasons = seasons(details),
			selectedSeason = if (part.seasonsFailure == null) part.selected?.toString() else FailedSeasons,
			rows = listOf(parts.cast(item.people), parts.extras(details), parts.similar(details), details.discover.row(strings)),
			sheets = parts.sheets(details, menu, canCollect = canPlay),
			visit = details.visit,
		)
	}

	/** Without specials, which nobody counts as a season. */
	private fun seasonCount(item: BaseItemDto, part: SeriesPart): Int? =
		(part.seasons?.takeIf { it.isNotEmpty() }?.count { !it.isSpecials } ?: item.childCount)?.takeIf { it > 0 }

	private fun playActions(details: ItemDetails): List<DetailAction> {
		val next = details.nextEpisode
		return listOfNotNull(
			parts.primary(playLabel(next)),
			DetailAction(ItemAction.Restart, strings[R.string.crackflix_item_restart], CrackflixIcons.RotateCcw).takeIf { next?.remaining != null },
		)
	}

	/** What the play button of a series says when it goes on with [next]. */
	fun playLabel(next: BaseItemDto?): String {
		val number = next?.let(itemText::number)
		val left = next?.remaining
		return when {
			left != null && number != null -> strings[R.string.crackflix_item_resume_number, number, text.timeLeft(left)]
			left != null -> strings[R.string.crackflix_item_resume, text.timeLeft(left)]
			number != null -> strings[R.string.crackflix_item_play_number, number]
			else -> strings[R.string.crackflix_item_play]
		}
	}

	private fun resumeChip(details: ItemDetails): MetaChip? {
		val left = details.nextEpisode?.remaining ?: return null
		val label = dotted(details.nextEpisode?.let(itemText::number), text.timeLeft(left)) ?: return null
		return MetaChip.Label(label.uppercase(Locale.getDefault()), ChipTone.Green, CrackflixIcons.RotateCcw)
	}

	private fun facts(item: BaseItemDto, watched: Int?, total: Int?): List<Fact> {
		fun names(kind: PersonKind) = item.people.orEmpty().filter { it.type == kind }.mapNotNull(BaseItemPerson::name).distinct()
		val creators = names(PersonKind.CREATOR)
		val makers = creators.ifEmpty { names(PersonKind.DIRECTOR) }
		return listOfNotNull(
			makers.takeIf { it.isNotEmpty() }?.let {
				Fact(
					strings[if (creators.isEmpty()) R.string.crackflix_item_directed_by else R.string.crackflix_item_created_by],
					it.take(2).joinToString(", "),
				)
			},
			names(PersonKind.ACTOR).takeIf { it.isNotEmpty() }
				?.let { Fact(strings[R.string.crackflix_item_starring], it.take(2).joinToString(", ")) },
			item.studios?.firstOrNull()?.name?.let { Fact(strings[R.string.crackflix_item_studio], it) },
			watched?.let { Fact(strings[R.string.crackflix_item_your_progress], strings[R.string.crackflix_item_watched_of, it, total ?: it]) },
		)
	}

	private fun seasons(details: ItemDetails): List<Season> {
		val part = details.series
		if (part.seasonsFailure != null) {
			return listOf(Season(FailedSeasons, strings[R.string.crackflix_item_seasons], notice = strings.notice(part.seasonsFailure)))
		}
		return part.seasons.orEmpty().map { season ->
			val episodes = part.episodes[season.id]
			Season(
				id = season.id.toString(),
				label = itemText.season(season).orEmpty(),
				episodes = episodes?.map { card(it, season) },
				episodeCount = episodes?.size ?: season.childCount,
				unwatchedCount = season.userData?.unplayedItemCount?.takeIf { it > 0 },
				nextEpisode = episodes?.let { next(it, part.next) }?.id?.toString(),
				notice = part.failures[season.id]?.let(strings::notice),
			)
		}
	}

	/** Where to go on in a season: what the server suggests when that is in here, or the first episode that was not watched. */
	private fun next(episodes: List<BaseItemDto>, suggested: BaseItemDto?) =
		episodes.firstOrNull { it.id == suggested?.id } ?: episodes.firstOrNull { it.isAvailable && it.userData?.played != true }

	private fun card(episode: BaseItemDto, season: BaseItemDto): EpisodeCard {
		val unavailable = parts.unavailable(episode)
		return EpisodeCard(
			id = episode.id.toString(),
			title = episode.name.orEmpty(),
			// Specials can be shown among the episodes they belong to.
			number = if (episode.parentIndexNumber == season.indexNumber) {
				itemText.shortNumber(episode)
			} else {
				text.episode(episode.parentIndexNumber, episode.indexNumber)
			},
			detail = unavailable ?: episode.runtime?.let(text::duration),
			overview = episode.overview,
			art = art.landscape(episode),
			progress = episode.progress,
			watched = episode.userData?.played == true,
			playable = episode.isAvailable,
			unavailable = unavailable != null,
		)
	}

	companion object {
		/** Stands in for the seasons when they could not be loaded. */
		const val FailedSeasons = "seasons"
	}
}
