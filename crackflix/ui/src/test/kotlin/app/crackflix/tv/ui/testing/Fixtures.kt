package app.crackflix.tv.ui.testing

import app.crackflix.tv.ui.component.IndexLetter
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RowStyle

/** The titles used throughout the designs, with the hue each one is drawn in. */
object Fixtures {
	/** A card as the design draws it. The id is the title in kebab case. */
	fun card(title: String, meta: String, hue: Int, progress: Int = 0, watched: Boolean = false, type: MediaType? = null) = MediaCard(
		id = title.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-'),
		title = title,
		meta = meta,
		art = Art(seed = title, hue = hue),
		progress = progress.takeIf { it > 0 }?.div(100f),
		watched = watched,
		type = type,
	).let { it.copy(reflection = Reflection(it.id, title, listOf(meta), art = it.art)) }

	val nightjar = card("Nightjar", "S04 E09 · 18m left", 262, progress = 72).copy(
		playable = true,
		reflection = Reflection(
			id = "nightjar",
			title = "Nightjar",
			facts = listOf("2026", "TV-MA", "4 Seasons", "Thriller · Drama"),
			chips = listOf(
				MetaChip.Stars("8.3"),
				MetaChip.Tmdb("81%"),
				MetaChip.Critics("94%"),
				MetaChip.video("4K HDR10"),
				MetaChip.audio("Dolby Atmos · 7.1"),
			),
			overview = "A harbour-town detective works a case that keeps folding back into her own family. Season four moves the story " +
				"out to the islands, where nobody wants it solved.",
			backdrop = Art(seed = "Nightjar", hue = 208),
			badge = "New season",
		),
	)

	val continueWatching = MediaRow(
		id = "resume",
		title = "Continue watching",
		detail = "6 items",
		style = RowStyle.Landscape,
		cards = listOf(
			nightjar,
			card("Harbourlight", "S03 E01 · 41m left", 28, 14),
			card("Copper Sky", "1h 12m left", 16, 55),
			card("Field Notes", "S01 E02 · 6m left", 148, 88),
			card("The Silent Coast", "S02 E04 · 29m left", 196, 41),
			card("Vesper Station", "S04 E09 · 33m left", 238, 23),
		).map { it.copy(playable = true) },
	)

	val recentMovies = MediaRow(
		id = "recent-movies",
		title = "Recently added Movies",
		detail = "321 items",
		cards = listOf(
			card("Ashgrove", "2026", 14),
			card("The Winter Ledger", "2025", 212),
			card("Salt & Iron", "2026", 36),
			card("Paper Lanterns", "2024", 330),
			card("Nine Rivers", "2025", 168),
			card("Undertow", "2024", 232),
			card("Glasshouse", "2026", 96),
			card("The Quiet Fleet", "2023", 258),
			card("Marrow Lane", "2025", 8),
		),
	)

	val recentSeries = MediaRow(
		id = "recent-series",
		title = "Recently added TV Shows",
		detail = "48 items",
		cards = recentMovies.cards.reversed().map { it.copy(id = "tv-${it.id}") },
	)

	/** The first movies of the library drawings, in order. */
	val library: List<MediaCard> = listOf(
		card("Airglow", "2021", 205, watched = true),
		card("Alder", "2019", 148),
		card("Amberdown", "2024", 32),
		card("Anchorage Blue", "2018", 218, watched = true),
		card("Ashgrove", "2026", 14),
		card("The Atlas Room", "2022", 268, 34),
		card("Backwater", "2020", 176),
		card("Ballast", "2023", 44, watched = true),
		card("Beacon Hill", "2017", 196),
		card("Blackthorn", "2025", 288),
		card("Blue Hour", "2021", 232, watched = true),
		card("Bright Cold Day", "2019", 58),
		card("Cairn", "2024", 128),
		card("Cape Weather", "2016", 188, 71),
		card("Carrier Pigeon", "2022", 340),
		card("Cinder", "2018", 8),
		card("Clearwater", "2025", 168),
		card("Cold Open", "2020", 252),
		card("Copper Sky", "2024", 16),
		card("Crane Song", "2021", 112, watched = true),
		card("The Cutting Room", "2019", 302),
		card("Dead Reckoning", "2026", 212),
		card("Deep Field", "2022", 240),
		card("Driftwood", "2024", 20),
		card("Dry Season", "2018", 96, watched = true),
	)

	/** A library of [count] items that repeats [library] with unique ids. */
	fun longLibrary(count: Int): List<MediaCard> = List(count) { index ->
		library[index % library.size].let { if (index < library.size) it else it.copy(id = "${it.id}-$index") }
	}

	/** Cast circles, in the hues of the drawings. */
	val cast: List<MediaCard> = listOf(
		"Ilse Marren" to "Detective Vey",
		"Tobias Crane" to "Aldo",
		"Nour Haddad" to "Sgt. Pell",
		"Emil Vance" to "The Ferryman",
		"Rosa Delgado" to "Marn",
		"Kai Bergström" to "Ivo",
		"Jun Watanabe" to "Dr. Sable",
		"Adaeze Okoro" to "Commissioner",
	).mapIndexed { index, (name, role) -> card(name, role, 190 + index * 22) }

	val letters: List<IndexLetter> = ("#ABCDEFGHIJKLMNOPQRSTUVWXYZ").map { IndexLetter(it.toString()) }
}
