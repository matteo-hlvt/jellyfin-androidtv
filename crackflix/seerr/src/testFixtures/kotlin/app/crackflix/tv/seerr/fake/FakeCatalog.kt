package app.crackflix.tv.seerr.fake

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.LocalDate

internal const val MOVIE = "movie"
internal const val SERIES = "tv"

internal class FakePerson(val id: Int, val name: String, val birthday: String, val place: String, val department: String = "Acting")

internal class FakeSeason(val number: Int, val episodes: Int, val airDate: String) {
	/** One episode a week. */
	fun airDateOf(episode: Int): LocalDate = LocalDate.parse(airDate).plusWeeks(episode - 1L)
}

internal class FakeTitle(
	val id: Int,
	val type: String,
	val name: String,
	val date: String,
	val tagline: String,
	val overview: String,
	val genres: List<Int>,
	val score: Double,
	val votes: Int,
	val cast: List<Pair<Int, String>>,
	val director: Int,
	val seasons: List<FakeSeason> = emptyList(),
	val language: String = "en",
) {
	val poster = "/poster$type$id.jpg"
	val backdrop = "/backdrop$type$id.jpg"
}

/**
 * An invented catalogue. None of these titles and people exist.
 *
 * @param today What is still to come lies some days after it, so that it stays that way however long this file exists.
 */
internal class FakeCatalog(private val today: LocalDate) {
	private fun inDays(days: Long) = today.plusDays(days).toString()

	val genres = mapOf(
		18 to "Drama", 28 to "Action", 35 to "Comedy", 53 to "Thriller", 80 to "Crime", 878 to "Science Fiction", 9648 to "Mystery",
	)

	val people = listOf(
		FakePerson(9001, "Ilse Varga", "1984-03-11", "Szeged, Hungary"),
		FakePerson(9002, "Tomas Reyk", "1971-09-30", "Akureyri, Iceland"),
		FakePerson(9003, "Noor Halabi", "1990-06-02", "Amman, Jordan"),
		FakePerson(9004, "Edda Lindqvist", "1965-12-19", "Lund, Sweden", department = "Directing"),
	)

	var titles = listOf(
		FakeTitle(
			501, MOVIE, "Salt & Iron", "2024-10-04", "Nothing rusts like a promise.",
			"Two sisters inherit a shipbreaking yard and the debts that come with it.",
			listOf(18, 80), 7.8, 1420, listOf(9001 to "Marta", 9003 to "Lena"), 9004,
		),
		FakeTitle(
			502, MOVIE, "Nightjar", "2025-02-14", "It only sings once.",
			"A sound engineer records something in the forest that answers back.",
			listOf(53, 9648), 6.9, 830, listOf(9002 to "Aron"), 9004,
		),
		FakeTitle(
			503, MOVIE, "The Lamplighter's Year", "2023-11-22", "Four seasons, one street.",
			"The last lamplighter of a harbour town trains a reluctant successor.",
			listOf(18), 8.1, 2210, listOf(9001 to "Ada", 9002 to "Joren"), 9004, language = "sv",
		),
		FakeTitle(
			504, MOVIE, "Orbit Nine", "2026-05-29", "Someone has to stay.",
			"A maintenance crew learns that the station they are repairing was never meant to come home.",
			listOf(878, 28), 7.2, 3050, listOf(9003 to "Captain Sayegh"), 9004,
		),
		FakeTitle(
			505, MOVIE, "Paper Harbour", inDays(16), "Fold carefully.",
			"A forger is asked to invent a town.", listOf(35, 80), 0.0, 0, listOf(9002 to "Lind"), 9004,
		),
		// Shares its number with the film "Salt & Iron", as happens on TMDB.
		FakeTitle(
			501, SERIES, "Northwind County", "2021-09-17", "Everyone knows. Nobody says.",
			"A deputy returns to the county she left and reopens the case that made her leave.",
			listOf(80, 18), 8.4, 5120, listOf(9001 to "Deputy Hale", 9002 to "Sheriff Moss"), 9004,
			listOf(
				FakeSeason(0, 2, "2021-12-20"), FakeSeason(1, 8, "2021-09-17"), FakeSeason(2, 8, "2023-02-03"),
				// In the middle of its run: the next episode is the fourth.
				FakeSeason(3, 6, inDays(-17)),
			),
		),
		FakeTitle(
			602, SERIES, "The Quiet Exchange", "2024-03-01", "Hold, please.",
			"Three switchboard operators run a private intelligence service from a hotel basement.",
			listOf(35, 9648), 7.5, 940, listOf(9003 to "Rima"), 9004,
			listOf(FakeSeason(1, 6, "2024-03-01"), FakeSeason(2, 6, "2025-03-07")),
		),
		FakeTitle(
			603, SERIES, "Tidewater", inDays(37), "The sea keeps accounts.",
			"A coastal village votes on whether to let itself be flooded.",
			listOf(18), 0.0, 0, listOf(9001 to "Mayor Olsen"), 9004, listOf(FakeSeason(1, 5, inDays(37))),
		),
	)

	/** Adds movies and as many series, for lists that take several pages. Only the first series has many seasons. */
	fun fill(count: Int) {
		titles = titles + (1..count).flatMap { n ->
			val seasons = (1..if (n == 1) 12 else 1).map { FakeSeason(it, 6, "2020-01-01") }
			listOf(MOVIE to "Film $n", SERIES to "Show $n").map { (type, name) ->
				FakeTitle(
					1000 + n, type, name, "2020-01-01", "t", "o", listOf(18), 7.0, 800 - n, listOf(9001 to "X"), 9004,
					seasons = if (type == SERIES) seasons else emptyList(),
				)
			}
		}
	}

	fun find(type: String, id: Int): FakeTitle? = titles.firstOrNull { it.type == type && it.id == id }

	fun listEntry(title: FakeTitle, media: JsonObject?): JsonObject = buildJsonObject {
		common(title, media)
		put("mediaType", title.type)
		putJsonArray("genreIds") { title.genres.forEach { add(JsonPrimitive(it)) } }
	}

	fun details(title: FakeTitle, media: JsonObject?): JsonObject = buildJsonObject {
		common(title, media)
		put("tagline", title.tagline)
		putJsonArray("genres") { title.genres.forEach { id -> addJsonObject { put("id", id); put("name", genres[id]) } } }
		put("credits", credits(title))
		putJsonArray("keywords") {
			addJsonObject { put("id", 1); put("name", "small town") }
			addJsonObject { put("id", 2); put("name", "secret") }
		}
		putJsonArray("relatedVideos") {
			addJsonObject { put("site", "YouTube"); put("key", "fakeClip${title.id}"); put("name", "Clip"); put("type", "Clip") }
			addJsonObject { put("site", "YouTube"); put("key", "fakeTrailer${title.id}"); put("name", "Trailer"); put("type", "Trailer") }
		}
		putJsonArray("productionCompanies") {
			addJsonObject { put("id", 71); put("name", "Gull Street Pictures"); put("logoPath", "/gull.png") }
		}
		putJsonObject("externalIds") { put("imdbId", "tt000${title.id}") }
		if (title.type == MOVIE) movieDetails(title) else seriesDetails(title)
	}

	fun season(title: FakeTitle, season: FakeSeason): JsonObject = buildJsonObject {
		put("id", title.id * 100 + season.number)
		put("seasonNumber", season.number)
		put("name", seasonName(season))
		put("overview", "Season ${season.number} of ${title.name}.")
		put("airDate", season.airDate)
		put("posterPath", title.poster)
		putJsonArray("episodes") { (1..season.episodes).forEach { add(episode(title, season, it)) } }
	}

	fun person(person: FakePerson): JsonObject = buildJsonObject {
		put("id", person.id)
		put("name", person.name)
		put("birthday", person.birthday)
		put("deathday", null as String?)
		put("knownForDepartment", person.department)
		put("placeOfBirth", person.place)
		put("biography", "${person.name} was invented for this catalogue.")
		put("profilePath", "/person${person.id}.jpg")
	}

	fun personEntry(person: FakePerson): JsonObject = buildJsonObject {
		put("id", person.id)
		put("mediaType", "person")
		put("name", person.name)
		put("profilePath", "/person${person.id}.jpg")
		put("knownFor", JsonArray(titles.filter { title -> title.cast.any { it.first == person.id } }.take(2).map { listEntry(it, null) }))
	}

	fun personCredits(person: FakePerson, media: (FakeTitle) -> JsonObject?): JsonObject = buildJsonObject {
		put("id", person.id)
		putJsonArray("cast") {
			for (title in titles) for ((id, character) in title.cast) {
				if (id == person.id) add(credit(title, media(title), "character", character))
			}
		}
		putJsonArray("crew") {
			for (title in titles) if (title.director == person.id) add(credit(title, media(title), "job", "Director"))
		}
	}

	private fun credit(title: FakeTitle, media: JsonObject?, field: String, role: String) =
		JsonObject(listEntry(title, media) + (field to JsonPrimitive(role)))

	private fun JsonObjectBuilder.common(title: FakeTitle, media: JsonObject?) {
		put("id", title.id)
		put(if (title.type == MOVIE) "title" else "name", title.name)
		put(if (title.type == MOVIE) "originalTitle" else "originalName", title.name)
		put(if (title.type == MOVIE) "releaseDate" else "firstAirDate", title.date)
		put("overview", title.overview)
		put("originalLanguage", title.language)
		put("popularity", title.votes / 10.0)
		put("voteAverage", title.score)
		put("voteCount", title.votes)
		put("posterPath", title.poster)
		put("backdropPath", title.backdrop)
		if (media != null) put("mediaInfo", media)
	}

	private fun JsonObjectBuilder.movieDetails(title: FakeTitle) {
		put("status", "Released")
		put("runtime", 90 + title.id % 60)
		put("budget", 12_000_000)
		put("revenue", 48_500_000)
		putJsonObject("collection") { put("id", 77); put("name", "Harbour Stories"); put("posterPath", "/harbour.jpg") }
		putJsonObject("releases") {
			putJsonArray("results") {
				for ((country, rating) in listOf("US" to "PG-13", "DE" to "12")) addJsonObject {
					put("iso_3166_1", country)
					putJsonArray("release_dates") {
						addJsonObject { put("certification", ""); put("type", 1) }
						addJsonObject { put("certification", rating); put("type", 3) }
					}
				}
			}
		}
	}

	private fun JsonObjectBuilder.seriesDetails(title: FakeTitle) {
		put("status", "Returning Series")
		put("inProduction", true)
		val latest = title.seasons.last()
		val (aired, coming) = (1..latest.episodes).partition { latest.airDateOf(it) <= today }
		put("lastAirDate", aired.lastOrNull()?.let { latest.airDateOf(it).toString() })
		put("numberOfSeasons", title.seasons.count { it.number > 0 })
		put("numberOfEpisodes", title.seasons.filter { it.number > 0 }.sumOf { it.episodes })
		put("episodeRunTime", JsonArray(listOf(JsonPrimitive(48))))
		putJsonArray("networks") { addJsonObject { put("id", 91); put("name", "Channel Fern"); put("logoPath", "/fern.png") } }
		putJsonObject("contentRatings") {
			putJsonArray("results") { addJsonObject { put("iso_3166_1", "US"); put("rating", "TV-14") } }
		}
		put("nextEpisodeToAir", coming.firstOrNull()?.let { episode(title, latest, it) } ?: JsonNull)
		putJsonArray("seasons") {
			for (season in title.seasons) addJsonObject {
				put("id", title.id * 100 + season.number)
				put("seasonNumber", season.number)
				put("name", seasonName(season))
				put("episodeCount", season.episodes)
				put("airDate", season.airDate)
				put("posterPath", title.poster)
			}
		}
	}

	private fun credits(title: FakeTitle) = buildJsonObject {
		put("cast", buildJsonArray {
			title.cast.forEachIndexed { index, (id, character) ->
				val person = people.first { it.id == id }
				addJsonObject {
					put("id", id)
					put("name", person.name)
					put("character", character)
					put("order", index)
					put("profilePath", "/person$id.jpg")
				}
			}
		})
		put("crew", buildJsonArray {
			val director = people.first { it.id == title.director }
			addJsonObject { put("id", director.id); put("name", director.name); put("job", "Director"); put("department", "Directing") }
		})
	}

	private fun episode(title: FakeTitle, season: FakeSeason, number: Int) = buildJsonObject {
		put("id", title.id * 1000 + season.number * 100 + number)
		put("seasonNumber", season.number)
		put("episodeNumber", number)
		put("name", "Chapter $number")
		put("overview", "What happens in chapter $number.")
		put("airDate", season.airDateOf(number).toString())
		put("stillPath", "/still${title.id}x${season.number}x$number.jpg")
		put("voteAverage", title.score)
	}

	private fun seasonName(season: FakeSeason) = if (season.number == 0) "Specials" else "Season ${season.number}"
}
