package app.crackflix.tv.ui.seerr.browse

import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.Choice
import app.crackflix.tv.ui.browse.ChoiceGroup
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.browse.SortField
import app.crackflix.tv.ui.detail.PersonFact
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.testing.Fixtures

/** The Seerr pages as the drawings show them. */
object SeerrFixtures {
	private fun titles(vararg titles: Triple<String, Int, Int>, type: MediaType = MediaType.Movie) =
		titles.map { (title, year, hue) -> Fixtures.card(title, year.toString(), hue, type = type) }

	private fun List<MediaCard>.withStatus(vararg status: Pair<Int, RequestStatus>): List<MediaCard> {
		val byIndex = status.toMap()
		return mapIndexed { index, card -> card.copy(status = byIndex[index] ?: card.status) }
	}

	private fun MediaCard.describedAs(facts: List<String>, vararg chips: MetaChip, overview: String) =
		copy(reflection = Reflection(id, title, facts, chips.toList(), overview, art))

	private val movieTitles = titles(
		Triple("Brand New Day", 2026, 6),
		Triple("The Odyssey", 2026, 216),
		Triple("No Way Back", 2022, 260),
		Triple("Wildwater", 2026, 210),
		Triple("Disclosure Day", 2026, 30),
		Triple("Masters of Nine", 2026, 44),
		Triple("Obsession", 2025, 96),
		Triple("The Death of Rook", 2026, 168),
		Triple("Paper Lanterns 5", 2026, 62),
		Triple("The Devil’s Mouth", 2026, 288),
		Triple("The Odyssey (1954)", 1954, 190),
		Triple("Moana Tides", 2026, 232),
		Triple("Salt & Ember", 2025, 14),
		Triple("Hunter’s Green", 2026, 128),
		Triple("The Quiet Fleet", 2024, 244),
		Triple("Ninety Nights", 2026, 340),
		Triple("Under the Pier", 2023, 78),
		Triple("Cardinal Sound", 2026, 300),
		Triple("A Small Fire", 2025, 52),
		Triple("The Glass Orchard", 2026, 176),
		Triple("Vantage Point Zero", 2026, 108),
		Triple("Low Country", 2022, 20),
		Triple("Second Harvest", 2024, 150),
		Triple("Black Kettle", 2025, 268),
	)

	private val lead = Fixtures.card("Brand New Day", "2026", 205, type = MediaType.Movie).copy(id = "lead").describedAs(
		listOf("2026", "2h 11m", "Drama"),
		MetaChip.Stars("7.9"),
		MetaChip.Critics("88%"),
		MetaChip.Tmdb("86%"),
		MetaChip.Status(RequestStatus.NotInLibrary),
		overview = "Trending on Seerr today · requested by 4 people on this server.",
	)

	private val popular = titles(
		Triple("Hollow Tide", 2025, 18),
		Triple("The People That Wait", 2024, 44),
		Triple("Stowaway Season", 2026, 196),
		Triple("The Stolen Coast", 2023, 148),
		Triple("Beastward II", 2026, 6),
		Triple("Dante Falls", 2025, 52),
		Triple("Nine Rivers", 2025, 172),
		Triple("Copper Verge", 2022, 316),
		Triple("The Long Field", 2015, 88),
	).withStatus(
		0 to RequestStatus.Available,
		2 to RequestStatus.Downloading,
		3 to RequestStatus.Requested,
		5 to RequestStatus.Approved,
	)

	val rows = listOf(
		MediaRow("trending", "Trending this week", cards = listOf(lead) + movieTitles.take(12)),
		MediaRow("popular-movies", "Popular movies", cards = popular),
		MediaRow("popular-shows", "Popular TV shows", cards = popular.map { it.copy(id = "tv-${it.id}", type = MediaType.Series) }),
	)

	private val popularity = SortControl(
		listOf(
			SortField("popularity", "Popularity", "Least popular first", "Most popular first", startsDescending = true),
			SortField("release", "Release date", "Oldest first", "Newest first", startsDescending = true),
		),
		selected = "popularity",
		isDescending = true,
	)

	private val genres = ChoiceGroup("genre", "Genre", listOf(Choice("drama", "Drama"), Choice("thriller", "Thriller")), isMultiple = true)
	private val view = listOf(ChoiceGroup("columns", "Posters per row", listOf(Choice("7", "7"), Choice("8", "8")), setOf("8")))

	private val movieCards = movieTitles.withStatus(
		1 to RequestStatus.Requested,
		3 to RequestStatus.Available,
		6 to RequestStatus.Downloading,
		9 to RequestStatus.Approved,
		12 to RequestStatus.Requested,
		14 to RequestStatus.Available,
		16 to RequestStatus.PartiallyAvailable,
		19 to RequestStatus.Unknown,
	).map { card ->
		if (card.id != "wildwater") card
		else card.describedAs(
			listOf("2026", "1h 54m", "Thriller"),
			MetaChip.Stars("7.4"),
			MetaChip.Critics("81%"),
			MetaChip.Tmdb("78%"),
			MetaChip.Status(RequestStatus.Available),
			overview = "A river guide takes one last party downstream, past the stretch of water she swore she would never run again.",
		)
	}

	/** A long list of which only the first page has loaded. */
	val movies = BrowseListing(
		content = items(movieCards + List(5_926) { null }),
		sort = popularity,
		filter = FilterControl(groups = listOf(genres)),
		view = view,
		legend = "Discover · sorted by popularity",
	)

	fun items(cards: List<MediaCard?>) = BrowseContent.Items(LibraryItems(cards))

	val requests = listOf(
		Fixtures.card("Salt & Iron", "2026", 36, type = MediaType.Movie).copy(status = RequestStatus.Downloading),
		Fixtures.card("Nightjar", "2019", 254, type = MediaType.Series).copy(status = RequestStatus.PartiallyAvailable),
		Fixtures.card("The Odyssey", "2026", 216, type = MediaType.Movie).copy(status = RequestStatus.Requested),
		Fixtures.card("Harbourlight", "2021", 28, type = MediaType.Series).copy(status = RequestStatus.Approved),
		Fixtures.card("Obsession", "2025", 96, type = MediaType.Movie).copy(status = RequestStatus.Declined),
		Fixtures.card("Wildwater", "2026", 210, type = MediaType.Movie).copy(status = RequestStatus.Available),
		Fixtures.card("Low Country", "2022", 20, type = MediaType.Movie).copy(status = RequestStatus.Failed),
		Fixtures.card("The Extraordinarily Long Winter of the Northern Lights", "2024", 300, type = MediaType.Series)
			.copy(status = RequestStatus.Requested),
		Fixtures.card("Glasshouse", "2026", 96, type = MediaType.Movie).copy(status = RequestStatus.Unknown),
	)

	val requestDetails = mapOf(
		"salt-iron" to RequestDetail("30 Jul"),
		"nightjar" to RequestDetail("12 Jul", listOf(3, 1, 2, 5)),
		"the-odyssey" to RequestDetail("9 Jul"),
		"harbourlight" to RequestDetail("28 Jun", listOf(2)),
		"obsession" to RequestDetail("20 Jun"),
		"wildwater" to RequestDetail("3 May"),
		"the-extraordinarily-long-winter-of-the-northern-lights" to RequestDetail("30 Nov 2025", listOf(0, 1, 2, 3, 4, 5, 6)),
	)

	val quotas = listOf(RequestQuota(MediaType.Movie, 3, 10, 7), RequestQuota(MediaType.Series, 0, 5, null))

	/** The section on [tab] with the content the drawings show there. */
	fun state(tab: SeerrTab) = SeerrState(
		selectedTab = tab,
		listing = when (tab) {
			SeerrTab.Discover -> BrowseListing(BrowseContent.Rows(rows))
			SeerrTab.Movies, SeerrTab.Shows -> movies
			SeerrTab.Requests -> BrowseListing(items(requests))
		},
		source = "Seerr",
		connection = ConnectionStatus("Online · 2 ms"),
		requestDetails = requestDetails,
		quotas = quotas,
	)

	private val shows = setOf(2, 5, 7, 12, 19, 21)
	private val credits = titles(
		Triple("Salt & Iron", 2019, 268),
		Triple("Harbour Twelve", 2004, 14),
		Triple("Nightjar", 2019, 254),
		Triple("Harbour Thirteen", 2007, 22),
		Triple("Saving Private Vey", 1998, 44),
		Triple("Marram", 2021, 176),
		Triple("The Good Shepherdess", 2006, 196),
		Triple("Northbound", 2016, 78),
		Triple("The Departed Coast", 2006, 232),
		Triple("Coldwater Bay", 2011, 202),
		Triple("Chasing Amber", 1997, 268),
		Triple("The Surveyor", 2013, 118),
		Triple("Winter Harbour", 2013, 30),
		Triple("Rounders", 1998, 148),
		Triple("The Long Field", 2015, 88),
		Triple("Stuck On You", 2003, 288),
		Triple("Syriana Line", 2005, 30),
		Triple("Harbour Eleven", 2001, 6),
		Triple("The Talented Mr. Marn", 1999, 210),
		Triple("Winter Assembly", 2009, 340),
		Triple("Good Will Harbour", 1997, 62),
		Triple("Paper Harbour", 2022, 118),
		Triple("Low Country", 2008, 202),
		Triple("The Nightingale Run", 2004, 254),
	).withStatus(
		0 to RequestStatus.Available,
		2 to RequestStatus.Requested,
		5 to RequestStatus.Downloading,
		6 to RequestStatus.Available,
		9 to RequestStatus.Approved,
		12 to RequestStatus.Requested,
		14 to RequestStatus.Downloading,
	).mapIndexed { index, card -> if (index in shows) card.copy(type = MediaType.Series) else card }

	val person = SeerrPersonState(
		breadcrumb = listOf("Discover", "Movies", "Salt & Iron", "Cast", "Ilse Marren"),
		name = "Ilse Marren",
		portrait = Art(seed = "Ilse Marren", hue = 190),
		summary = listOf("Actor", "38 in library", "219 on TMDB"),
		facts = listOf(
			PersonFact("Born", "29 Jan 1974", "52"),
			PersonFact("Birthplace", "Haverfordwest, Wales"),
			PersonFact("Department", "Acting"),
			PersonFact("Known for", "Nightjar · Northbound"),
		),
		biography = "A stage-trained actor known for long, quiet performances in coastal thrillers. She has led four seasons of " +
			"Nightjar, and before that spent a decade at the Northlight company — best known there as the surveyor in the original run " +
			"of Salt & Iron.",
		credits = BrowseListing(
			content = items(
				listOf(
					credits.first().describedAs(
						listOf("2019", "1h 58m", "Ada Kerrin"),
						MetaChip.Stars("8.1"),
						MetaChip.Critics("92%"),
						MetaChip.Tmdb("88%"),
						MetaChip.Status(RequestStatus.Available),
						overview = "Lead role · a smuggler's widow keeps the family trade alive one winter too long.",
					),
				) + credits.drop(1) + List(195) { null },
			),
			sort = popularity.by("release"),
			filter = FilterControl(groups = listOf(genres)),
			view = view,
		),
	)
}
