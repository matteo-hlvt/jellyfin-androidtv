package app.crackflix.tv.ui.detail

import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.EpisodeCard
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.Season
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.model.VersionInfo
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.Fixtures.card
import app.crackflix.tv.ui.theme.ChipTone

/** The detail pages of the drawings. */
object DetailFixtures {
	val LongText = List(12) {
		"A harbour-town detective works a case that keeps folding back into her own family. Season four moves the story out to the " +
			"islands, where nobody wants it solved."
	}.joinToString(" ")

	private val watched = DetailAction("watched", "Mark as watched", CrackflixIcons.Check)
	private val list = DetailAction("list", "Add to a list", CrackflixIcons.ListPlus)
	private val more = DetailAction("more", "More", CrackflixIcons.Ellipsis)
	private val trailer = DetailAction("trailer", "Trailer", CrackflixIcons.Clapperboard, DetailAction.Style.Secondary)

	private fun primary(label: String) =
		DetailAction("play", label, CrackflixIcons.Play, DetailAction.Style.Primary, isIconFilled = true)

	val sheets: Map<String, DetailSheet> = mapOf(
		VersionsSheet to DetailSheet.Versions(
			listOf(
				Option("remux", "2160p Remux", "HEVC 10-BIT · HDR10 · TrueHD Atmos 7.1", "48.2 GB"),
				Option("web", "1080p WEB-DL", "H.264 · SDR · E-AC-3 5.1", "9.4 GB"),
				Option("mobile", "720p", "H.264 · SDR · AAC 2.0", "2.1 GB"),
			),
			selected = "remux",
		),
		"trailer" to DetailSheet.Trailers(
			listOf(Option("t1", "Official trailer", value = "2:14"), Option("t2", "Teaser", value = "0:48")),
		),
		"more" to DetailSheet.Menu(
			listOf(
				Option("shuffle", "Shuffle", icon = CrackflixIcons.Shuffle),
				Option("restart", "Play from the beginning", icon = CrackflixIcons.RotateCcw),
				Option("series", "Go to series", icon = CrackflixIcons.Tv),
				Option("delete", "Delete from server", icon = CrackflixIcons.Trash2),
			),
		),
		"list" to DetailSheet.Playlists(
			listOf(
				Option("friday", "Friday night", value = "12 items", icon = CrackflixIcons.ListVideo),
				Option("coast", "Coastal thrillers", value = "4 items", icon = CrackflixIcons.ListVideo),
			),
		),
		"delete" to DetailSheet.Confirm(
			"Delete Salt & Iron?",
			"This removes the files from the server for everyone. It can't be undone.",
			"Delete",
		),
	)

	val movie = MovieDetailState(
		breadcrumb = listOf("Movies", "Salt & Iron"),
		info = TitleInfo(
			title = "Salt & Iron",
			poster = Art(seed = "Salt & Iron", hue = 30),
			backdrop = Art(seed = "Salt & Iron", hue = 20),
			facts = listOf("2026", "R", "2h 08m", "Drama · Western"),
			chips = listOf(
				MetaChip.Stars("7.6"),
				MetaChip.Tmdb("76%"),
				MetaChip.Critics("88%"),
				MetaChip.video("2160p HDR10"),
				MetaChip.audio("Dolby Atmos · 7.1"),
			),
			tagline = "The land keeps its own ledger.",
			overview = "A blacksmith and a surveyor spend one dry summer arguing over a fence line, until the argument becomes the only " +
				"thing holding the valley together.",
		),
		actions = listOf(primary("Play"), trailer, watched, DetailAction("favorite", "Add to favorites", CrackflixIcons.Heart), list, more),
		version = VersionInfo(
			name = "2160p Remux",
			format = "HEVC 10-BIT · HDR10 · 48.2 GB",
			playMethod = "Direct play",
			facts = listOf(
				Fact("Audio", "TrueHD Atmos 7.1", CrackflixIcons.Volume2),
				Fact("Subtitles", "English SDH", CrackflixIcons.Captions),
				Fact("Bitrate", "54 Mbps", CrackflixIcons.Gauge),
				Fact("Library", "Movies · 4K", CrackflixIcons.Server),
				Fact("Added", "3 days ago", CrackflixIcons.Calendar),
			),
			others = "2 other versions",
		),
		rows = listOf(
			MediaRow("cast", "Cast & crew", "24 people", RowStyle.Cast, Fixtures.cast),
			MediaRow("similar", "More like this", "From your library", cards = Fixtures.recentMovies.cards),
		),
		sheets = sheets,
	)

	private fun episode(number: Int, title: String, length: String, hue: Int, progress: Int, overview: String) = EpisodeCard(
		id = "e$number",
		title = title,
		number = "E%02d".format(number),
		detail = length,
		overview = overview,
		art = Art(seed = title, hue = hue),
		progress = progress / 100f,
		watched = progress == 100,
		playable = true,
	)

	val episodes = listOf(
		episode(9, "Drift", "48m", 238, 62, "Vey follows the ferry manifest to a name that was struck from the record."),
		episode(10, "The Islands", "46m", 205, 0, "A storm keeps everyone on the wrong side of the water for three days."),
		episode(8, "Salt Flats", "44m", 196, 100, "The dig turns up something older than the case, and older than the town."),
		episode(7, "The Long Dusk", "51m", 268, 100, "Aldo makes an offer that only works if nobody asks where the money came from."),
		episode(6, "Kelpie", "43m", 148, 100, "A child’s story about the harbour turns out to be an accurate account."),
	)

	val series = SeriesDetailState(
		breadcrumb = listOf("TV Shows", "Nightjar"),
		info = TitleInfo(
			title = "Nightjar",
			poster = Art(seed = "Nightjar", hue = 268),
			backdrop = Art(seed = "Nightjar", hue = 225),
			facts = listOf("2019–2026", "TV-MA", "4 seasons · 38 episodes", "Thriller · Drama · Mystery"),
			chips = listOf(
				MetaChip.Stars("8.3"),
				MetaChip.Tmdb("81%"),
				MetaChip.Critics("94%"),
				MetaChip.Label("S4 E9 · 18M LEFT", ChipTone.Green, CrackflixIcons.RotateCcw),
			),
			overview = "A harbour-town detective works a case that keeps folding back into her own family. Season four moves the story " +
				"out to the islands, where nobody wants it solved.",
		),
		actions = listOf(
			primary("Resume S4 E9 · 18m left"),
			trailer,
			watched,
			DetailAction("favorite", "Remove from favorites", CrackflixIcons.Heart, active = ChipTone.Pink, isIconFilled = true),
			list,
			more,
		),
		facts = listOf(
			Fact("Created by", "Marit Solheim"),
			Fact("Starring", "Ilse Marren, Tobias Crane"),
			Fact("Studio", "Northlight"),
			Fact("Your progress", "34 of 38 watched"),
		),
		watched = .89f,
		seasons = listOf(
			Season("s4", "Season 4", episodes, episodeCount = 10, unwatchedCount = 3, nextEpisode = "e9"),
			Season("s3", "Season 3"),
			Season("s2", "Season 2"),
			Season("s1", "Season 1"),
			Season("s0", "Specials"),
		),
		rows = movie.rows,
		sheets = sheets,
	)

	private val guests = listOf(
		"Javon Ellery" to "Ash",
		"Lukas Gale" to "Tyler Clarkson",
		"Janet Song" to "The Therapist",
		"Janice Bell" to "Young Marn",
		"McKenna Rowe" to "Marn, age 10",
		"Jared Mick" to "Jake",
		"Olivia Apel" to "Ms. Kelly",
	).mapIndexed { index, (name, role) -> card(name, role, 140 + index * 28) }

	val episode = EpisodeDetailState(
		breadcrumb = listOf("TV Shows", "Nightjar", "Season 4", "Episode 7"),
		series = "Nightjar",
		info = TitleInfo(
			title = "The Long Dusk",
			backdrop = Art(seed = "The Long Dusk", hue = 199),
			facts = listOf("S04 E07", "23 May 2026", "51m", "Ends at 22:38"),
			chips = listOf(
				MetaChip.Stars("8.6"),
				MetaChip.Critics("91%"),
				MetaChip.Tmdb("84%"),
				MetaChip.video("2160p HDR10"),
				MetaChip.audio("Dolby Atmos · 7.1"),
				MetaChip.Label("TV-MA"),
			),
			overview = "Aldo makes an offer that only works if nobody asks where the money came from, and Vey spends the night reading a " +
				"ferry manifest she was told had been destroyed.",
		),
		actions = listOf(
			primary("Play episode"),
			DetailAction("watched", "Watched", CrackflixIcons.Check, DetailAction.Style.Secondary),
			DetailAction("favorite", "Add to favorites", CrackflixIcons.Heart),
			list,
			more.copy(icon = CrackflixIcons.EllipsisVertical),
		),
		version = VersionInfo(
			name = "2160p WEB-DL",
			format = "HEVC 10-BIT · HDR10 · 9.4 GB",
			playMethod = "Direct play",
			facts = listOf(
				Fact("Audio", "E-AC-3 Atmos 5.1", CrackflixIcons.Volume2),
				Fact("Subtitles", "English SDH", CrackflixIcons.Captions),
				Fact("Bitrate", "24 Mbps", CrackflixIcons.Gauge),
				Fact("Library", "TV Shows · 4K", CrackflixIcons.Server),
				Fact("Added", "6 days ago", CrackflixIcons.Calendar),
			),
			others = "1 other version",
		),
		rows = listOf(
			MediaRow("cast", "Cast & Crew", "Series regulars", RowStyle.Cast, Fixtures.cast),
			MediaRow("guests", "Guest stars", "This episode only", RowStyle.Cast, guests),
			MediaRow(
				"season",
				"More from season 4",
				style = RowStyle.Episode,
				cards = episodes.map { MediaCard(it.id, it.title, "${it.number} · ${it.detail}", it.art, it.progress, it.watched) },
			),
		),
		sheets = sheets,
	)

	val person = PersonDetailState(
		breadcrumb = listOf("TV Shows", "Nightjar", "Cast", "Ilse Marren"),
		name = "Ilse Marren",
		portrait = Art(seed = "Ilse Marren", hue = 205),
		backdrop = Art(seed = "Northbound", hue = 219),
		summary = listOf("Actor", "38 credits in this library", "219 on TMDB"),
		facts = listOf(
			PersonFact("Born", "29 Jan 1974", "52"),
			PersonFact("Birthplace", "Haverfordwest, Wales"),
			PersonFact("Department", "Acting"),
			PersonFact("Known for", "Nightjar · Northbound"),
		),
		biography = "A stage-trained actor known for long, quiet performances in coastal thrillers. She has led four seasons of Nightjar, " +
			"and before that spent a decade at the Northlight company, where she was best known for playing the surveyor in the original " +
			"run of Salt & Iron.",
		actions = listOf(
			DetailAction("favorite", "Favorite", CrackflixIcons.Heart, DetailAction.Style.Secondary),
			DetailAction("tmdb", "Show on the request server", CrackflixIcons.ZoomIn),
		),
		rows = listOf(
			MediaRow(
				"movies",
				"Movies",
				"6 in library",
				cards = listOf(
					card("Northbound", "2016", 205),
					card("Copper Sky", "2024", 16),
					card("Salt & Iron", "2026", 30),
					card("Nine Rivers", "2025", 168),
					card("Undertow", "2024", 232),
					card("The Quiet Fleet", "2023", 258),
				),
			),
			MediaRow(
				"discover",
				"Discover",
				"From TMDB",
				cards = listOf(
					card("The Salt Road", "2015", 22, type = MediaType.Movie),
					card("Northlight", "2013", 258, type = MediaType.Series),
					card("Fen", "2011", 168, type = MediaType.Movie),
					card("A Quiet Trade", "2009", 196, type = MediaType.Movie),
					card("Wrecker", "2008", 44, type = MediaType.Series),
					card("The Long Field", "2006", 288, type = MediaType.Movie),
					card("Sea Change", "2004", 120, type = MediaType.Movie),
					card("Harrow Bay", "2002", 74, type = MediaType.Series),
					card("The Ninth Room", "1999", 306, type = MediaType.Movie),
				),
			),
		),
	)

	val collection = CollectionDetailState(
		breadcrumb = listOf("Movies", "Collections", "The Salt Road Trilogy"),
		info = TitleInfo(
			title = "The Salt Road Trilogy",
			poster = Art(seed = "The Salt Road Trilogy", hue = 22),
			backdrop = Art(seed = "The Salt Road Trilogy", hue = 28),
			facts = listOf("3 movies", "2015–2021", "Drama · Western"),
			overview = "Three summers in the same valley, told by the people who stayed.",
		),
		actions = listOf(
			primary("Play all"),
			DetailAction("shuffle", "Shuffle", CrackflixIcons.Shuffle, DetailAction.Style.Secondary),
			more,
		),
		facts = listOf(
			Fact("Movies", "3", CrackflixIcons.Film),
			Fact("Total length", "6h 12m", CrackflixIcons.Clock),
		),
		watched = .33f,
		rows = listOf(MediaRow("items", "In this collection", "3 movies", cards = Fixtures.recentMovies.cards.take(3))),
	)
}
