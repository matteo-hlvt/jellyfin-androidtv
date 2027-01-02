package app.crackflix.tv.seerr.parse

import app.crackflix.tv.seerr.Credit
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.PersonDetails
import app.crackflix.tv.seerr.PersonSummary
import app.crackflix.tv.seerr.SearchResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey

/** Reads the lists of titles, people and credits. Entries without an id or a name are left out. */
internal object TitleParser {
	/** @param assumedType For lists of one kind, whose entries may leave the type out. */
	fun title(node: Node, assumedType: MediaType? = null): SeerrTitle? {
		val type = if (node.lacks("mediaType")) assumedType else mediaTypeOf(node.text("mediaType"))
		val id = node.int("id")
		val name = when (type) {
			MediaType.MOVIE -> node.text("title") ?: node.text("originalTitle")
			MediaType.SERIES -> node.text("name") ?: node.text("originalName")
			null -> null
		}
		if (type == null || id == null || name == null) return null
		val key = TitleKey(type, id)
		val library = LibraryRecord(node, key, accountId = null)
		val date = node.date(if (type == MediaType.MOVIE) "releaseDate" else "firstAirDate")
		return SeerrTitle(
			key = key,
			title = name,
			year = date?.year,
			date = date,
			posterPath = node.text("posterPath"),
			backdropPath = node.text("backdropPath"),
			voteAverage = node.double("voteAverage"),
			voteCount = node.int("voteCount"),
			overview = node.text("overview"),
			genreIds = node.ints("genreIds"),
			originalLanguage = node.text("originalLanguage"),
			status = library.status(is4k = false),
			status4k = library.status(is4k = true),
			blocklisted = library.blocklisted,
		)
	}

	fun searchResult(node: Node): SearchResult? = when (node.text("mediaType")) {
		"person" -> person(node)?.let(SearchResult::Person)
		else -> title(node)?.let(SearchResult::Title)
	}

	/** @return Null when the answer is not a list at all, which is different from an empty one. */
	fun <T> page(node: Node, item: (Node) -> T?): Page<T>? {
		if (node.lacks("results")) return null
		val items = node.nodes("results")
		val page = node.int("page") ?: 1
		return Page(
			items = items.mapNotNull(item),
			page = page,
			totalPages = node.int("totalPages") ?: page,
			totalResults = node.int("totalResults") ?: items.size,
		)
	}

	fun personDetails(node: Node, credits: Node): PersonDetails? {
		val id = node.int("id") ?: return null
		return PersonDetails(
			tmdbId = id,
			name = node.text("name") ?: return null,
			knownFor = node.text("knownForDepartment"),
			birthday = node.date("birthday"),
			deathday = node.date("deathday"),
			placeOfBirth = node.text("placeOfBirth"),
			biography = node.text("biography"),
			profilePath = node.text("profilePath"),
			cast = credits.nodes("cast").mapNotNull { credit(it, "character") },
			crew = credits.nodes("crew").mapNotNull { credit(it, "job") },
		)
	}

	private fun person(node: Node): PersonSummary? {
		val id = node.int("id") ?: return null
		val name = node.text("name") ?: return null
		return PersonSummary(id, name, node.text("profilePath"), node.nodes("knownFor").mapNotNull { title(it) })
	}

	private fun credit(node: Node, role: String): Credit? =
		title(node)?.let { Credit(it, role = node.text(role), episodeCount = node.int("episodeCount")) }
}
