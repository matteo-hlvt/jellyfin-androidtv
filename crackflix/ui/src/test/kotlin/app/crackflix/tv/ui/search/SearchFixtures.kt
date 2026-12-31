package app.crackflix.tv.ui.search

import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.Fixtures.card
import app.crackflix.tv.ui.theme.ChipTone

/** What the search drawings show. */
object SearchFixtures {
	val recent = listOf("nightjar", "copper sky", "1999")

	val saltAndIron = TopResult(
		card = card("Salt & Iron", "2026", 30),
		caption = "98% match · Movies library",
		facts = listOf("2026", "R", "2h 08m", "Drama · Western"),
		chips = listOf(
			MetaChip.Stars("7.8"),
			MetaChip.Tmdb("80%"),
			MetaChip.Critics("91%"),
			MetaChip.video("1080p"),
			MetaChip.audio("Dolby Atmos · 7.1"),
			MetaChip.state("In library"),
		),
		overview = "A blacksmith and a surveyor spend one dry summer arguing over a fence line.",
		actions = listOf(
			DetailAction("play", "Play", CrackflixIcons.Play, DetailAction.Style.Primary, isIconFilled = true),
			DetailAction("details", "Details", CrackflixIcons.Info, DetailAction.Style.Secondary),
			DetailAction("add", "Add to a list", CrackflixIcons.Plus),
		),
	)

	val matches = MediaRow(
		id = "matches",
		title = "Matches",
		detail = "From library · 12 items",
		cards = listOf(
			card("Salt Flats", "2019", 196, watched = true),
			card("The Salt Road", "2021", 210),
			card("Saltwater", "2019", 168, progress = 42),
			card("Salt & Ember", "2025", 14, watched = true),
			card("Saltburn Lane", "2016", 96),
			card("Assault on Saltmarsh", "2011", 268),
			card("The Salt Cellar", "1998", 52),
		),
	)

	private val titles = listOf(
		card("Salt of the Earth", "2014", 30, type = MediaType.Movie),
		card("Salt Water Moose", "1996", 128, type = MediaType.Movie),
		card("Salted Air", "2017", 244, type = MediaType.Movie),
		card("Saltkråkan", "1964", 340, type = MediaType.Series),
		card("Salt & Pepper", "1968", 78, type = MediaType.Movie),
		card("The Salt Mines", "1990", 190, type = MediaType.Series),
		card("Salt Lake Stories", "2021", 106, type = MediaType.Movie),
	)

	val discover = MediaRow(id = "discover", title = "Discover", detail = "From TMDB", cards = titles)

	val library = SearchState(
		query = "sal",
		recent = recent,
		voice = VoiceSearch.Ready,
		content = SearchContent.Results("sal", saltAndIron, listOf(matches, discover)),
	)

	val saltPath = TopResult(
		card = card("The Salt Path", "2024", 128, type = MediaType.Movie),
		caption = "98% match · From TMDB",
		facts = listOf("2024", "PG-13", "1h 55m", "Drama"),
		chips = listOf(
			MetaChip.Stars("7.1"),
			MetaChip.Tmdb("74%"),
			MetaChip.Critics("81%"),
			MetaChip.Label("Not in library", ChipTone.Amber),
		),
		overview = "A couple who lose everything walk six hundred miles of coast path with a tent and no plan.",
		actions = listOf(
			DetailAction("request", "Request", CrackflixIcons.Plus, DetailAction.Style.Primary),
			DetailAction("details", "Details", CrackflixIcons.Info, DetailAction.Style.Secondary),
		),
	)

	val others = MediaRow(
		id = "others",
		title = "Other results",
		detail = "From TMDB · 41 titles",
		cards = titles.mapIndexed { index, card ->
			card.copy(
				status = when (index) {
					1 -> RequestStatus.Available
					2 -> RequestStatus.Requested
					4 -> RequestStatus.Downloading
					else -> RequestStatus.NotInLibrary
				},
			)
		},
	)

	val seerr = SeerrSearchState(
		title = PageTitle("Search", detail = "Seerr", status = "Online · 2 ms"),
		tabs = listOf(
			Tab("search", "Search", CrackflixIcons.Search),
			Tab("discover", "Discover"),
			Tab("movies", "Movies"),
			Tab("shows", "TV Shows"),
			Tab("requests", "Requests"),
		),
		selectedTab = "search",
		search = SearchState(
			query = "salt",
			recent = recent,
			voice = VoiceSearch.Ready,
			content = SearchContent.Results("salt", saltPath, listOf(others)),
		),
	)

	val longTitle = TopResult(
		card = card("The Extraordinary and Mostly Forgotten Voyages of the Salt Merchant's Seventh Daughter", "2003", 210)
			.copy(art = Art(seed = "voyages", hue = 210)),
		overview = "It begins with a map nobody can read. " + "She sails on, past islands that are on no chart, looking for the one. ".repeat(4),
		actions = saltAndIron.actions,
	)

	val suggestions = listOf(Fixtures.recentMovies.copy(title = "Popular in your library", detail = null))
}
