package app.crackflix.tv.requests.section

import app.crackflix.tv.item.ItemText
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.seerr.PersonDetails
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.detail.PersonFact
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.seerr.browse.SeerrPersonState
import java.time.temporal.ChronoUnit
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.PersonKind

/** Turns what TMDB knows about an actor or crew member into their page. @property titles does the same for single titles. */
internal class SeerrPersonMapper(
	val titles: RequestMapper,
	private val itemText: ItemText,
	private val text: MediaText,
	private val strings: Strings,
) {
	/** The page without its titles. [person] is null until it has loaded. */
	fun page(person: PersonDetails?, credits: List<PersonCredit>): SeerrPersonState {
		val places = listOf(strings[R.string.crackflix_requests_discover], strings[R.string.crackflix_requests_people])
		if (person == null) return SeerrPersonState(places, name = "")
		val inLibrary = credits.count { it.isInLibrary }
		return SeerrPersonState(
			breadcrumb = places + person.name,
			name = person.name,
			portrait = titles.portrait(person.name, person.profilePath),
			summary = listOfNotNull(
				person.work?.let(itemText::role),
				strings[R.string.crackflix_item_in_library, inLibrary].takeIf { inLibrary > 0 },
				strings[R.string.crackflix_requests_on_tmdb, credits.size].takeIf { credits.isNotEmpty() },
			),
			facts = facts(person, credits).take(MaxFacts),
			biography = person.biography?.takeIf { it.isNotBlank() },
		)
	}

	private fun facts(person: PersonDetails, credits: List<PersonCredit>): List<PersonFact> {
		val born = person.birthday
		val died = person.deathday
		val age = born?.let { ChronoUnit.YEARS.between(it, died ?: itemText.today).toString() }
		val department = person.work?.let(itemText::department) ?: person.knownFor?.takeIf { it.isNotBlank() }
		// What most people have rated is what most people know them for.
		val best = credits.sortedByDescending { it.title.voteCount ?: 0 }.map { it.title.title }.distinct().take(MaxKnownFor)
		// Half of a second title says nothing.
		val known = best.joinToString(" · ").takeIf { it.length <= KnownForLength } ?: best.first()
		return listOfNotNull(
			born?.let { PersonFact(strings[R.string.crackflix_item_born], text.date(it), age.takeIf { died == null }) },
			died?.let { PersonFact(strings[R.string.crackflix_item_died], text.date(it), age) },
			person.placeOfBirth?.takeIf { it.isNotBlank() }?.let { PersonFact(strings[R.string.crackflix_item_birthplace], it) },
			// Somebody who died already fills the panel without it.
			department?.takeIf { died == null }?.let { PersonFact(strings[R.string.crackflix_item_department], it) },
			known.takeIf { it.isNotEmpty() }?.let { PersonFact(strings[R.string.crackflix_item_known_for], it) },
		)
	}

	fun card(credit: PersonCredit): MediaCard {
		val card = titles.card(credit.title)
		return card.copy(reflection = card.reflection?.let { describe(it, credit) })
	}

	/** Adds what the person did for the title to what the pill says about it. */
	fun describe(details: Reflection, credit: PersonCredit): Reflection {
		val roles = listOfNotNull(
			credit.characters.takeIf { it.isNotEmpty() }?.let { strings[R.string.crackflix_requests_as, it.take(MaxRoles).joinToString()] },
			credit.jobs.takeIf { it.isNotEmpty() }?.take(MaxRoles)?.joinToString(),
		)
		return details.copy(facts = details.facts + roles)
	}

	/** TMDB names departments in English only. */
	private val PersonDetails.work: PersonKind?
		get() = when (knownFor) {
			"Acting" -> PersonKind.ACTOR
			"Directing" -> PersonKind.DIRECTOR
			"Writing" -> PersonKind.WRITER
			"Production" -> PersonKind.PRODUCER
			"Editing" -> PersonKind.EDITOR
			else -> null
		}

	private companion object {
		const val MaxFacts = 4
		const val MaxKnownFor = 2

		/** What fits in the panel. */
		const val KnownForLength = 22
		const val MaxRoles = 2
	}
}
