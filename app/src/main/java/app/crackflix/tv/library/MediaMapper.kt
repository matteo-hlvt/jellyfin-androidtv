package app.crackflix.tv.library

import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.ThumbShape
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.extensions.ticks
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.time.Duration

/** Turns library items into what cards, the Home hero and the detail pill show. Leaves out whatever the server does not know. */
class MediaMapper(
	private val art: ItemArt,
	private val text: MediaText,
	private val strings: Strings,
	private val clock: Clock = Clock.systemDefaultZone(),
) {
	/** A portrait card. An episode or season is shown as part of its series. */
	fun poster(item: BaseItemDto, withType: Boolean = false, withFavorite: Boolean = false): MediaCard {
		val isPartOfSeries = item.type == BaseItemKind.EPISODE || item.type == BaseItemKind.SEASON
		return MediaCard(
			id = item.id.toString(),
			title = (if (isPartOfSeries) item.seriesName else null) ?: item.name.orEmpty(),
			meta = when (item.type) {
				BaseItemKind.EPISODE -> item.episodeCode ?: item.name
				BaseItemKind.SEASON -> item.name
				else -> item.productionYear?.toString()
			},
			art = art.poster(item),
			progress = item.progress,
			watched = item.userData?.played == true,
			favorite = withFavorite && item.userData?.isFavorite == true,
			unwatchedCount = item.userData?.unplayedItemCount?.takeIf { it > 0 },
			type = item.mediaType().takeIf { withType },
			reflection = pill(item),
		)
	}

	/** A landscape card for something to play: an episode under the name of its series, a movie, or a program with its channel. */
	fun landscape(item: BaseItemDto): MediaCard {
		val left = item.remaining
		return MediaCard(
			id = item.id.toString(),
			title = item.seriesName?.takeIf { item.type == BaseItemKind.EPISODE } ?: item.name.orEmpty(),
			meta = dotted(
				if (item.type == BaseItemKind.PROGRAM) item.channelName else item.episodeCode,
				when {
					item.type == BaseItemKind.PROGRAM ->
						item.endDate?.let { strings[R.string.crackflix_ends_at, text.time(it.atZone(ZoneId.systemDefault()).toInstant())] }
					left != null -> text.timeLeft(left)
					item.type == BaseItemKind.EPISODE -> item.name
					else -> item.runtime?.let(text::duration)
				},
			),
			art = art.landscape(item),
			progress = item.progress,
			watched = item.userData?.played == true,
			playable = true,
			reflection = pill(item, isWide = true),
		)
	}

	/** One of the libraries of the server. */
	fun library(view: BaseItemDto): MediaCard {
		val id = view.id.toString()
		val name = view.name.orEmpty()
		return MediaCard(id, name, art = art.landscape(view), reflection = Reflection(id, name))
	}

	fun castMember(person: BaseItemPerson) = MediaCard(
		id = person.id.toString(),
		title = person.name.orEmpty(),
		meta = person.role?.takeIf { it.isNotBlank() },
		art = art.portrait(person),
	)

	/**
	 * What the Home hero says about [item]. An episode is introduced by its series, so pass [series] once it is known: until then
	 * the hero shows no more than what the episode knows about it.
	 */
	fun hero(item: BaseItemDto, series: BaseItemDto? = null): Reflection {
		val about = series ?: item
		val isEpisode = item.type == BaseItemKind.EPISODE
		return Reflection(
			id = item.id.toString(),
			title = item.seriesName?.takeIf { isEpisode } ?: item.name.orEmpty(),
			facts = listOfNotNull(
				about.years,
				about.officialRating,
				if (about.type == BaseItemKind.EPISODE) null else about.length,
				about.genresLabel,
			),
			chips = scores(about) + formats(item),
			overview = about.overview?.takeUnless { isEpisode && series == null },
			logo = art.logo(item) ?: series?.let(art::logo),
			backdrop = art.backdrop(item) ?: series?.let(art::backdrop),
			badge = item.newsLabel(),
		)
	}

	/**
	 * What the pill above a library says about [item].
	 *
	 * @param isWide whether its picture has the shape of a [landscape] card.
	 */
	fun pill(item: BaseItemDto, isWide: Boolean = item.type == BaseItemKind.EPISODE): Reflection = Reflection(
		id = item.id.toString(),
		title = item.seriesName?.takeIf { item.type == BaseItemKind.EPISODE } ?: item.name.orEmpty(),
		facts = when (item.type) {
			BaseItemKind.EPISODE -> {
				val left = item.remaining
				listOfNotNull(item.episodeCode, item.runtime?.let(text::duration), left?.let(text::timeLeft), left?.let(text::endsAt))
			}

			else -> listOfNotNull(item.years, item.officialRating, item.length, item.remaining?.let(text::timeLeft))
		},
		chips = scores(item) + formats(item) + listOfNotNull(stateChip(item)),
		overview = item.overview,
		art = if (isWide) art.landscape(item) else art.poster(item),
		artShape = if (isWide) ThumbShape.Landscape else ThumbShape.Poster,
	)

	/** Ratings of the audience and of critics. */
	fun scores(item: BaseItemDto): List<MetaChip> = listOfNotNull(
		item.communityRating?.takeIf { it > 0 }?.let { MetaChip.Stars(text.score(it)) },
		item.criticRating?.takeIf { it > 0 }?.let { MetaChip.Critics(text.percent(it)) },
	)

	/** Resolution and audio format. Only known for items that were loaded with their media sources. */
	fun formats(item: BaseItemDto): List<MetaChip> = listOfNotNull(
		item.defaultSource?.videoStream?.videoLabel?.let(MetaChip::video),
		item.defaultSource?.audioStream?.audioLabel?.let(MetaChip::audio),
	)

	private fun stateChip(item: BaseItemDto): MetaChip? = when {
		item.remaining != null -> strings[R.string.crackflix_resume]
		item.userData?.played == true -> strings[R.string.crackflix_watched]
		else -> null
	}?.let { MetaChip.state(it.uppercase(Locale.getDefault())) }

	private val BaseItemDto.episodeCode: String?
		get() = if (type == BaseItemKind.EPISODE) text.episode(parentIndexNumber, indexNumber, indexNumberEnd) else null

	/** "2024", or "2019–2026" for a series that ended and "2019–" for one that goes on. */
	val BaseItemDto.years: String?
		get() {
			val start = productionYear ?: return null
			if (type != BaseItemKind.SERIES) return start.toString()
			val end = endDate?.year?.takeIf { it > start }
			return when {
				status.equals("Continuing", ignoreCase = true) -> "$start–"
				end != null -> "$start–$end"
				else -> start.toString()
			}
		}

	/** The number of seasons of a series, or the running time of anything else. */
	private val BaseItemDto.length: String?
		get() = if (type == BaseItemKind.SERIES) childCount?.takeIf { it > 0 }?.let(text::seasons) else runtime?.let(text::duration)

	/** Its first genres: "Drama · Western". */
	val BaseItemDto.genresLabel: String? get() = genres.orEmpty().take(2).joinToString(" · ").ifEmpty { null }

	/** Marks episodes that aired in the last days, and the start of a new season for a month. */
	private fun BaseItemDto.newsLabel(): String? {
		if (type != BaseItemKind.EPISODE) return null
		val age = premiereDay?.let { ChronoUnit.DAYS.between(it, LocalDate.now(clock)) } ?: return null
		return when {
			age !in 0..NewSeasonDays -> null
			indexNumber == 1 && (parentIndexNumber ?: 0) > 1 -> strings[R.string.crackflix_new_season]
			age <= NewEpisodeDays -> strings[R.string.crackflix_new_episode]
			else -> null
		}
	}

	private companion object {
		const val NewEpisodeDays = 7
		const val NewSeasonDays = 30
	}
}

private fun BaseItemDto.mediaType(): MediaType? = when (type) {
	BaseItemKind.MOVIE -> MediaType.Movie
	BaseItemKind.SERIES, BaseItemKind.SEASON, BaseItemKind.EPISODE -> MediaType.Series
	else -> null
}

val BaseItemDto.runtime: Duration? get() = runTimeTicks?.takeIf { it > 0 }?.ticks

/** What is left of an item that was started and not finished. */
val BaseItemDto.remaining: Duration?
	get() {
		val position = userData?.playbackPositionTicks?.takeIf { it > 0 }?.ticks ?: return null
		return runtime?.minus(position)?.takeIf { it.isPositive() }
	}

/** How much of a started item was watched, 0 to 1. */
val BaseItemDto.progress: Float?
	get() {
		val position = userData?.playbackPositionTicks?.takeIf { it > 0 } ?: return null
		val total = runTimeTicks?.takeIf { it > 0 } ?: return null
		return (position.toDouble() / total).toFloat().coerceIn(0f, 1f)
	}

/** The day something premiered. The server sends midnight in UTC, which the SDK converts to a local time that may be a day earlier. */
val BaseItemDto.premiereDay: LocalDate?
	get() = premiereDate?.day

/** The day this stands for, when the server means a date without a time. See [premiereDay]. */
val LocalDateTime.day: LocalDate?
	get() = takeIf { it.year > 1 }?.atZone(ZoneId.systemDefault())?.withZoneSameInstant(ZoneOffset.UTC)?.toLocalDate()
