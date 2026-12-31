package app.crackflix.tv.ui.seerr.detail

import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.Fixtures.card

/** The Seerr title pages of the drawings. */
object SeerrDetailFixtures {
	private val related = listOf(
		card("Hollow Tide", "1961", 24),
		card("The People That Wait", "1977", 38),
		card("Stowaway Season", "1936", 196),
		card("The Stolen Coast", "2018", 148),
		card("Beastward II", "1991", 12),
		card("Dante Falls", "1911", 42),
		card("Nine Rivers", "2025", 168),
		card("Ashfield Line", "2004", 286),
		card("Harrow & Sons", "2019", 60),
	)

	private fun rows(people: Int, series: Set<Int>) = listOf(
		MediaRow("cast", "Cast & crew", "$people people", RowStyle.Cast, Fixtures.cast),
		MediaRow(
			"similar",
			"More like this",
			"From TMDB",
			cards = related.mapIndexed { index, card -> card.copy(type = if (index in series) MediaType.Series else MediaType.Movie) },
		),
		MediaRow("recommended", "Recommendations", "From TMDB", cards = related.reversed().map { it.copy(id = "r-${it.id}") }),
	)

	val menu = RequestMenu(
		facts = listOf("2026", "2h 08m", "Drama · Western"),
		profile = "Sander",
		quality = RequestOption(
			"2160p Remux",
			choices = listOf(Option("hd", "1080p"), Option("remux", "2160p Remux"), Option("any", "Any")),
			selected = "remux",
		),
		rootFolder = RequestOption(
			"/media/movies",
			"2.4 TB free",
			listOf(Option("movies", "/media/movies", value = "2.4 TB free"), Option("kids", "/media/kids", value = "800 GB free")),
			"movies",
		),
		server = RequestOption(
			"Radarr · main",
			choices = listOf(Option("main", "Radarr · main"), Option("4k", "Radarr · 4K")),
			selected = "main",
		),
		notify = NotifyOption(isOn = true, detail = "Push to your phone and this TV"),
		terms = RequestTerms.AutoApproved,
	)

	/** What a profile without further permissions gets. */
	val plainMenu = RequestMenu(menu.facts, menu.profile, terms = RequestTerms.NeedsApproval)

	val movie = SeerrTitleState(
		breadcrumb = listOf("Discover", "Movies", "Salt & Iron"),
		info = TitleInfo(
			title = "Salt & Iron",
			poster = Art(seed = "Salt & Iron", hue = 30),
			backdrop = Art(seed = "Salt & Iron", hue = 20),
			facts = listOf("2026", "R", "2h 08m", "Drama · Western"),
			chips = listOf(MetaChip.Stars("7.6"), MetaChip.Tmdb("76%"), MetaChip.Critics("88%")),
			tagline = "The land keeps its own ledger.",
			overview = "A blacksmith and a surveyor spend one dry summer arguing over a fence line, until the argument becomes the only " +
				"thing holding the valley together.",
		),
		status = RequestStatus.NotInLibrary,
		metadata = SeerrMetadata(
			stars = "7.6",
			critics = "88%",
			release = "Released",
			language = "English",
			budget = "$18,000,000",
			studio = "Ninefold Pictures",
			qualityProfile = "2160p",
		),
		menu = menu,
		trailers = listOf(Option("t1", "Official trailer")),
		rows = rows(24, setOf(1, 4, 6, 8)),
	)

	val request = RequestInfo(
		steps = listOf(
			RequestStep(RequestStep.Stage.Requested, RequestStep.Progress.Done, "2h ago"),
			RequestStep(RequestStep.Stage.Approved, RequestStep.Progress.Done, "Auto · 1h 54m ago"),
			RequestStep(RequestStep.Stage.Downloading, RequestStep.Progress.Current, "14 min left · 38.4 GB", .62f),
			RequestStep(RequestStep.Stage.Available, RequestStep.Progress.Upcoming),
		),
		isOwn = true,
		requestedAt = "2h ago",
		rootFolder = "/media/movies/",
		qualityProfile = "2160p Remux",
		canCancel = true,
	)

	val requestedMovie = movie.copy(
		info = movie.info.copy(chips = movie.info.chips + MetaChip.video("2160p HDR10") + MetaChip.audio("Dolby Atmos · 7.1")),
		status = RequestStatus.Downloading,
		menu = null,
		request = request,
	)

	val seasons = SeasonChoice(
		listOf(
			RequestSeason("s1", "Season 1", SeasonStatus.InLibrary, isRequestable = false, 8),
			RequestSeason("s2", "Season 2", SeasonStatus.InLibrary, isRequestable = false, 10),
			RequestSeason("s3", "Season 3", SeasonStatus.Missing(2), isRequestable = true, 10),
			RequestSeason("s4", "Season 4", SeasonStatus.NotRequested, isRequestable = true, 10),
			RequestSeason("s0", "Specials", SeasonStatus.Airs("12 Sep"), isRequestable = true, 4),
		),
		preselected = setOf("s3", "s4"),
	)

	val series = SeerrTitleState(
		breadcrumb = listOf("Discover", "TV Shows", "Northwind County"),
		info = TitleInfo(
			title = "Northwind County",
			poster = Art(seed = "Northwind County", hue = 265),
			backdrop = Art(seed = "Northwind County", hue = 255),
			facts = listOf("2021–2026", "TV-MA", "4 Seasons · 38 Episodes", "Drama · Crime"),
			chips = listOf(MetaChip.Stars("8.2"), MetaChip.Tmdb("84%"), MetaChip.Critics("92%")),
			tagline = "Everyone here is somebody’s alibi.",
			overview = "A county sheriff inherits four open cases and the neighbours who caused them, and finds every road out of town runs " +
				"past somebody she grew up with.",
		),
		status = RequestStatus.NotInLibrary,
		metadata = SeerrMetadata(
			stars = "8.2",
			critics = "92%",
			release = "Returning series",
			network = "Halden Broadcasting",
			language = "English",
			nextEpisode = "12 Sep 2026",
			qualityProfile = "1080p",
		),
		menu = RequestMenu(
			facts = listOf("2021–2026", "4 seasons · 38 episodes", "Drama · Crime"),
			profile = "Sander",
			quality = RequestOption("1080p", choices = listOf(Option("hd", "1080p"), Option("uhd", "2160p")), selected = "hd"),
			rootFolder = RequestOption("/media/tv", "2.4 TB free"),
			server = RequestOption("Sonarr main"),
			terms = RequestTerms.AutoApproved,
			seasons = seasons,
		),
		trailers = listOf(Option("t1", "Official trailer"), Option("t2", "Season 4 teaser")),
		rows = rows(31, setOf(0, 1, 3, 4, 6, 8)),
	)

	/** A long-running series: everything up to season 9 is in the library. */
	val manySeasons = SeasonChoice(
		List(24) { index ->
			val number = index + 1
			RequestSeason(
				id = "s$number",
				label = "Season $number",
				status = if (number < 10) SeasonStatus.InLibrary else if (number > 22) SeasonStatus.Requested else SeasonStatus.NotRequested,
				isRequestable = number in 10..22,
				episodeCount = 22,
			)
		},
	)
}
