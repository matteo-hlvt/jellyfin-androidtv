package app.crackflix.tv.item

import app.crackflix.tv.config.Deployment
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.day
import app.crackflix.tv.library.premiereDay
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.detail.PersonDetailState
import app.crackflix.tv.ui.detail.PersonFact
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.PersonKind
import java.time.temporal.ChronoUnit

/** The page of an actor or crew member. */
class PersonPageMapper(
	private val mapper: MediaMapper,
	private val art: ItemArt,
	private val parts: ItemPartsMapper,
	private val itemText: ItemText,
	private val text: MediaText,
	private val strings: Strings,
	private val deployment: Deployment,
) {
	fun page(item: BaseItemDto, part: PersonPart, breadcrumb: List<String>, discover: MediaRow): PersonDetailState {
		val work = workOf(item, part.known)
		val credits = part.movies.count + part.shows.count + part.episodes.count
		return PersonDetailState(
			breadcrumb = breadcrumb,
			name = item.name.orEmpty(),
			portrait = art.poster(item),
			backdrop = part.known.firstNotNullOfOrNull(art::backdrop) ?: (part.movies.items + part.shows.items).firstNotNullOfOrNull(art::backdrop),
			summary = listOfNotNull(
				work?.let(itemText::role),
				credits.takeIf { it > 0 }?.let { strings.quantity(R.plurals.crackflix_item_credits, it) },
			),
			facts = facts(item, part, work).take(MaxFacts),
			biography = item.overview?.takeIf { it.isNotBlank() },
			actions = listOfNotNull(
				item.userData?.let { parts.favorite(it.isFavorite, withLabel = true) },
				DetailAction(ItemAction.Tmdb, strings[R.string.crackflix_item_tmdb], CrackflixIcons.ZoomIn)
					.takeIf { deployment.seerrUrl != null && item.tmdbId != null },
			),
			rows = listOf(
				row(ItemRow.Movies, R.string.crackflix_item_movies, part.movies, RowStyle.Poster) { mapper.poster(it) },
				row(ItemRow.Shows, R.string.crackflix_item_shows, part.shows, RowStyle.Poster) { mapper.poster(it) },
				row(ItemRow.Episodes, R.string.crackflix_item_episodes, part.episodes, RowStyle.Landscape) {
					mapper.landscape(it).copy(playable = false)
				},
				discover,
			),
		)
	}

	private fun facts(item: BaseItemDto, part: PersonPart, work: PersonKind?): List<PersonFact> {
		val born = item.premiereDay
		val died = item.endDate?.day
		val age = born?.let { ChronoUnit.YEARS.between(it, died ?: itemText.today).toString() }
		return listOfNotNull(
			born?.let { PersonFact(strings[R.string.crackflix_item_born], text.date(it), age.takeIf { died == null }) },
			died?.let { PersonFact(strings[R.string.crackflix_item_died], text.date(it), age) },
			item.productionLocations?.firstOrNull { it.isNotBlank() }?.let { PersonFact(strings[R.string.crackflix_item_birthplace], it) },
			// Somebody who died already fills the panel without it.
			work?.takeIf { died == null }?.let(itemText::department)?.let { PersonFact(strings[R.string.crackflix_item_department], it) },
			part.known.mapNotNull { it.name }.take(2).takeIf { it.isNotEmpty() }
				?.let { PersonFact(strings[R.string.crackflix_item_known_for], it.joinToString(" · ")) },
		)
	}

	/** What they did most often in their best titles. The server does not say what somebody's profession is. */
	private fun workOf(item: BaseItemDto, known: List<BaseItemDto>): PersonKind? = known
		.flatMap { title -> title.people.orEmpty().filter { it.id == item.id }.map { it.type }.distinct() }
		.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

	private fun row(id: String, title: Int, credits: Credits, style: RowStyle, card: (BaseItemDto) -> MediaCard) = MediaRow(
		id = id,
		title = strings[title],
		detail = strings[R.string.crackflix_item_in_library, credits.count],
		style = style,
		cards = credits.items.distinctBy { it.id }.map(card),
	)

	private companion object {
		const val MaxFacts = 4
	}
}

val BaseItemDto.tmdbId: Int? get() = providerIds?.entries?.firstOrNull { it.key.equals("Tmdb", ignoreCase = true) }?.value?.toIntOrNull()
