package app.crackflix.tv.requests.section

import app.crackflix.tv.seerr.Credit
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.PersonDetails
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.Choice
import app.crackflix.tv.ui.browse.ChoiceGroup
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.FilterToggle
import org.jellyfin.androidtv.R

/** A title somebody worked on, with everything they did for it. */
internal class PersonCredit(val title: SeerrTitle, val characters: List<String>, val jobs: List<String>, val isCast: Boolean) {
	val isCrew: Boolean get() = jobs.isNotEmpty() || !isCast
	val isInLibrary: Boolean get() = title.status == DisplayStatus.AVAILABLE || title.status == DisplayStatus.PARTIALLY_AVAILABLE
}

/** Every title once. TMDB lists one for each character and each job. */
internal val PersonDetails.credits: List<PersonCredit>
	get() {
		val played = cast.groupBy { it.title.key }
		val made = crew.groupBy { it.title.key }
		return (cast + crew).map { it.title }.distinctBy { it.key }.map { title ->
			PersonCredit(title, played[title.key].roles, made[title.key].roles, isCast = title.key in played)
		}
	}

private val List<Credit>?.roles get() = orEmpty().mapNotNull { credit -> credit.role?.takeIf { it.isNotBlank() } }.distinct()

/** Undated titles and those without a score are last in either direction. */
internal fun List<PersonCredit>.sortedBy(sorting: CatalogSorting): List<PersonCredit> {
	val byTitle = sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title.title })
	fun <T : Comparable<T>> by(value: (SeerrTitle) -> T?): List<PersonCredit> {
		val (known, unknown) = byTitle.partition { value(it.title) != null }
		return (if (sorting.isDescending) known.sortedByDescending { value(it.title) } else known.sortedBy { value(it.title) }) + unknown
	}
	return when (sorting.order) {
		CatalogOrder.Title -> if (sorting.isDescending) byTitle.asReversed() else byTitle
		CatalogOrder.Score -> by { title -> title.voteAverage?.takeIf { it > 0 } }
		CatalogOrder.Released, CatalogOrder.Popularity -> by { it.date }
	}
}

/** Filters for the work of one person. Those that would not leave anything out are not offered. */
internal class PersonFilters(private val strings: Strings) {
	fun control(credits: List<PersonCredit>, current: FilterControl? = null): FilterControl? {
		val types = credits.mapTo(HashSet()) { it.title.key.type }
		val libraryChoice = credits.any { it.isInLibrary } && !credits.all { it.isInLibrary }
		val control = FilterControl(
			toggles = listOfNotNull(FilterToggle(InLibrary, strings[R.string.crackflix_requests_in_library_only]).takeIf { libraryChoice })
				.map { toggle -> toggle.copy(isOn = current?.toggles?.any { it.id == toggle.id && it.isOn } == true) },
			groups = listOfNotNull(
				group(TypeGroup, R.string.crackflix_requests_type, Movies to R.string.crackflix_movies_title, Shows to R.string.crackflix_shows_title)
					.takeIf { types.size > 1 },
				group(RoleGroup, R.string.crackflix_requests_role, Cast to R.string.crackflix_requests_cast, Crew to R.string.crackflix_requests_crew)
					.takeIf { credits.any { it.isCast } && credits.any { it.isCrew } },
			).map { group -> group.copy(selected = current?.groups?.find { it.id == group.id }?.selected.orEmpty()) },
		)
		if (control.toggles.isEmpty() && control.groups.isEmpty()) return null
		return control.copy(resultCount = apply(control, credits).size)
	}

	fun apply(control: FilterControl?, credits: List<PersonCredit>): List<PersonCredit> {
		fun chosen(id: String) = control?.groups?.find { it.id == id }?.selected?.singleOrNull()
		val isInLibraryOnly = control?.toggles?.any { it.id == InLibrary && it.isOn } == true
		val type = when (chosen(TypeGroup)) {
			Movies -> MediaType.MOVIE
			Shows -> MediaType.SERIES
			else -> null
		}
		val role = chosen(RoleGroup)
		return credits.filter { credit ->
			(!isInLibraryOnly || credit.isInLibrary) &&
				(type == null || credit.title.key.type == type) &&
				(role != Cast || credit.isCast) &&
				(role != Crew || credit.isCrew)
		}
	}

	private fun group(id: String, label: Int, vararg choices: Pair<String, Int>) =
		ChoiceGroup(id, strings[label], choices.map { (choice, name) -> Choice(choice, strings[name]) })

	companion object {
		const val InLibrary = "in-library"
		const val TypeGroup = "type"
		const val Movies = "movies"
		const val Shows = "shows"
		const val RoleGroup = "role"
		const val Cast = "cast"
		const val Crew = "crew"
	}
}
