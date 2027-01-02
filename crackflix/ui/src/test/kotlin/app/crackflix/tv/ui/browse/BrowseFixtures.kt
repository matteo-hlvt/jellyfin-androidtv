package app.crackflix.tv.ui.browse

import app.crackflix.tv.ui.component.TileCard
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.ThumbShape
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.Fixtures.card

/** The content of the library, category and favorites drawings. */
object BrowseFixtures {
	private val movieTabs = listOf(LibraryTab.Recommended, LibraryTab.Library, LibraryTab.Genres, LibraryTab.Collections)
	private val showTabs = listOf(LibraryTab.Recommended, LibraryTab.Library, LibraryTab.Genres, LibraryTab.Studios)

	private fun chips(stars: String, critics: String, tmdb: String, video: String, audio: String, state: String? = null) = listOfNotNull(
		MetaChip.Stars(stars),
		MetaChip.Critics(critics),
		MetaChip.Tmdb(tmdb),
		MetaChip.video(video),
		MetaChip.audio(audio),
		state?.let { MetaChip.state(it) },
	)

	private fun MediaCard.describedBy(
		facts: List<String>,
		chips: List<MetaChip>,
		overview: String,
		shape: ThumbShape = ThumbShape.Poster,
	) = copy(reflection = Reflection(id, title, facts, chips, overview, art, shape))

	private const val CopperSkyOverview =
		"A mining town gets one summer of weather nobody can explain, and one visitor nobody can place."
	private const val NightjarOverview = "Season four moves the story out to the islands, where nobody wants it solved."

	private val copperSky = card("Copper Sky", "1h 12m left", 28, 55).copy(id = "copper-sky-next").describedBy(
		listOf("2024", "R", "1h 58m", "1h 12m left"),
		chips("7.8", "87%", "80%", "1080p", "EAC3 · 5.1", "RESUME"),
		CopperSkyOverview,
		ThumbShape.Landscape,
	)
	private val nightjar = Fixtures.nightjar.copy(art = Art(hue = 268)).describedBy(
		listOf("S04 E09", "48m", "18m left", "Ends at 21:58"),
		chips("8.3", "94%", "81%", "2160p HDR10", "Dolby Atmos · 7.1", "RESUME"),
		NightjarOverview,
		ThumbShape.Landscape,
	)

	private val topRated = listOf(
		card("Ashgrove", "2026", 14, watched = true),
		card("Blackthorn", "2025", 288, watched = true),
		card("Cape Weather", "2016", 188),
		card("Nine Rivers", "2025", 168, watched = true),
		card("Paper Lanterns", "2024", 330, watched = true),
		card("Deep Field", "2022", 240, watched = true),
		card("Crane Song", "2021", 112),
		card("Marrow Lane", "2025", 8, watched = true),
		card("The Quiet Fleet", "2023", 258, watched = true),
	)
	private val similar = listOf(
		card("Hollow Tide", "1961", 24),
		card("The People That Wait", "1977", 38),
		card("Stowaway Season", "1936", 196),
		card("The Stolen Coast", "2018", 148),
		card("Beastward II", "1991", 12),
		card("Dante Falls", "1911", 42),
		card("Nine Rivers", "2025", 168),
		card("Tidewater Nine", "1984", 268),
	)

	val movieRows = listOf(
		MediaRow("next", "Next up", "5 movies", RowStyle.Landscape, continued(copperSky)),
		MediaRow("top-rated", "Top rated unwatched", "48 items", cards = topRated),
		MediaRow("because", "Because you watched Copper Sky", cards = similar),
	)
	private val showRows = listOf(
		MediaRow("next", "Next up", "9 episodes", RowStyle.Landscape, continued(nightjar)),
		MediaRow("top-rated", "Top rated series", cards = topRated.take(7)),
		MediaRow("recent", "Recently added series", "96 series", cards = similar),
	)

	private fun continued(first: MediaCard) =
		(listOf(first) + Fixtures.continueWatching.cards.filter { it.id != "nightjar" }).map { it.copy(playable = true) }

	val sort = SortControl(
		fields = listOf(
			SortField("name", "Name", "A to Z", "Z to A", isAlphabetical = true),
			SortField("added", "Date added", "Oldest first", "Newest first", startsDescending = true),
			SortField("released", "Release date", "Oldest first", "Newest first", startsDescending = true),
			SortField("rating", "Rating", "Lowest first", "Highest first", startsDescending = true),
			SortField("runtime", "Runtime", "Shortest first", "Longest first"),
			SortField("random", "Random", hasDirection = false),
		),
		selected = "name",
	)

	val genreNames = listOf(
		"Action", "Animation", "Comedy", "Documentary", "Drama", "Family", "Fantasy", "History", "Horror", "Kids", "Music", "Mystery",
		"Romance", "Sci-Fi", "Thriller",
	)
	val filter = FilterControl(
		toggles = listOf(FilterToggle("unwatched", "Unwatched only"), FilterToggle("favorites", "Favorites only")),
		groups = listOf(
			ChoiceGroup("genre", "Genre", genreNames.map { Choice(it.lowercase(), it) }, isMultiple = true),
			ChoiceGroup("year", "Year", listOf("2020s", "2010s", "2000s", "1990s").map { Choice(it, it) }, isMultiple = true),
			ChoiceGroup(
				"resolution",
				"Resolution",
				listOf(Choice("4k", "4K"), Choice("1080p", "1080p"), Choice("sd", "SD", enabled = false)),
			),
			ChoiceGroup("subtitles", "Subtitles", emptyList()),
		),
	)
	val activeFilter = filter.toggle("unwatched").with(filter.groups[0].choose("drama")).copy(resultCount = 124)

	val view = listOf(ChoiceGroup("columns", "Posters per row", (6..10).map { Choice("$it", "$it") }, setOf("8")))

	fun items(cards: List<MediaCard>): BrowseContent.Items {
		val initials = cards.map { it.title.removePrefix("The ").take(1) }
		return BrowseContent.Items(LibraryItems(cards, Fixtures.letters, initials.distinct().associateWith(initials::indexOf)))
	}

	fun movies(tab: LibraryTab, listing: BrowseListing) = LibraryState("Movies", MediaType.Movie, movieTabs, tab, listing, 383)
	fun shows(tab: LibraryTab, listing: BrowseListing) = LibraryState("TV Shows", MediaType.Series, showTabs, tab, listing, 96)

	val recommendedMovies = movies(LibraryTab.Recommended, BrowseListing(BrowseContent.Rows(movieRows)))
	val recommendedShows = shows(LibraryTab.Recommended, BrowseListing(BrowseContent.Rows(showRows)))
	val movieLibrary = movies(
		LibraryTab.Library,
		BrowseListing(items(Fixtures.longLibrary(383)), sort, activeFilter, view, "All items · sorted by name (A–Z) · unplayed first"),
	)
	val showLibrary = shows(
		LibraryTab.Library,
		BrowseListing(
			items(listOf(nightjarSeries) + Fixtures.longLibrary(95).map { it.copy(unwatchedCount = 2.takeIf { _ -> !it.watched }) }),
			sort,
			filter,
			view,
			"All series · sorted by name (A–Z)",
		),
	)

	private val genreHues = listOf(14, 268, 44, 168, 210, 32, 288, 24, 356, 190, 232, 246, 330, 196, 224)
	private val genreCounts = listOf(120, 207, 225, 12, 124, 169, 93, 22, 45, 35, 11, 25, 61, 88, 102)
	val genreTiles = genreNames.mapIndexed { index, name ->
		val hue = genreHues[index]
		TileCard(name.lowercase(), name, "${genreCounts[index]} items", listOf(Art(hue = hue), Art(hue = (hue + 24) % 360)))
	}
	val genres = movies(
		LibraryTab.Genres,
		BrowseListing(
			BrowseContent.Tiles(genreTiles + List(14) { genreTiles[it].copy(id = "more-$it") }),
			sort,
			view = view,
			legend = "29 genres · sorted by name (A–Z) · artwork sampled from each genre",
		),
	)

	private val studioHues = listOf(
		"Northlight" to 9, "Harbour Films" to 22, "Kestrel Media" to 196, "Pale Fire" to 268, "Longshore" to 148, "Ninth Ward" to 330,
		"The Atlas Room" to 96,
	)
	val studios = shows(
		LibraryTab.Studios,
		BrowseListing(
			BrowseContent.Tiles(studioHues.map { (name, hue) -> TileCard(name.lowercase(), name, art = listOf(Art(hue = hue))) }),
			sort,
			view = view,
			legend = "Grouped by network / studio · sorted by name",
		),
	)

	private val afterburn = card("Afterburn", "2026", 205, watched = true).describedBy(
		listOf("2026", "R", "1h 49m"),
		chips("6.9", "58%", "73%", "1080p", "DTS-HD · 5.1", "WATCHED"),
		"Two salvage divers take one last contract on a wreck the navy says was never there.",
	)
	val action = CategoryState(
		title = "Action movies",
		type = MediaType.Movie,
		listing = BrowseListing(
			items(listOf(afterburn) + Fixtures.longLibrary(119)),
			sort,
			activeFilter,
			view,
			"Genre: Action · sorted by name (A–Z)",
		),
		tabs = movieTabs,
		parentTab = LibraryTab.Genres,
	)

	private val nightjarSeries: MediaCard
		get() = card("Nightjar", "2019–2026", 268).copy(id = "nightjar-series", unwatchedCount = 2).describedBy(
			listOf("2019–2026", "TV-MA", "4 seasons", "38 episodes"),
			chips("8.3", "94%", "81%", "2160p", "Dolby Atmos · 7.1", "2 UNWATCHED"),
			NightjarOverview,
		)

	private fun favorites(tab: FavoritesTab, cards: List<MediaCard>, legend: String) = FavoritesState(
		selectedTab = tab,
		listing = BrowseListing(items(cards.map { it.copy(favorite = true) }), sort, filter, view, legend),
	)

	val favoriteMovies = favorites(
		FavoritesTab.Movies,
		listOf(
			card("Copper Sky", "2024", 16, 42).describedBy(
				listOf("2024", "R", "1h 58m"),
				chips("7.8", "87%", "80%", "1080p", "EAC3 · 5.1", "RESUME"),
				CopperSkyOverview,
			),
		) + similar.take(6),
		"Favorite movies · sorted by name (A–Z)",
	)
	val favoriteShows = favorites(
		FavoritesTab.Shows,
		listOf(nightjarSeries) + topRated.take(6),
		"Favorite series · sorted by name (A–Z)",
	)
	val favoriteEpisodes = favorites(
		FavoritesTab.Episodes,
		listOf(
			card("The Long Dusk", "Nightjar · S04 E07", 268).copy(playable = true).describedBy(
				listOf("Nightjar", "S04 E07", "51m", "23 May 2026"),
				chips("8.6", "91%", "84%", "1080p", "EAC3 · 5.1", "WATCHED"),
				"Aldo makes an offer that only works if nobody asks where the money came from.",
				ThumbShape.Landscape,
			),
		) + Fixtures.continueWatching.cards.drop(1).map { it.copy(playable = true) },
		"Favorite episodes · newest first",
	)

	private val guests = listOf(
		"Javon Ellery" to "Ash", "Lukas Gale" to "Tyler Clarkson", "Janet Song" to "The Therapist", "Janice Bell" to "Young Marn",
		"McKenna Rowe" to "Marn, age 10", "Jared Mick" to "Jake", "Olivia Apel" to "Ms. Kelly",
	).mapIndexed { index, (name, role) -> card(name, role, 140 + index * 28) }
	val favoritePeople = favorites(
		FavoritesTab.People,
		listOf(
			Fixtures.cast.first().describedBy(
				listOf("Actor", "Born 1974", "Haverfordwest, Wales"),
				listOf(MetaChip.Label("38 credits"), MetaChip.Label("6 unwatched")),
				"Known for Nightjar, Northbound and the original run of Salt & Iron.",
				ThumbShape.Circle,
			),
		) + Fixtures.cast.drop(1) + guests,
		"Favorite people · sorted by name (A–Z)",
	)
}
