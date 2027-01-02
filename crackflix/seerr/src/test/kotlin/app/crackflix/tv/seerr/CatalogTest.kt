package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeSeerr
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.test.runTest
import java.time.Instant
import java.time.LocalDate
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private fun <T> SeerrResult<T>.value(): T = shouldBeInstanceOf<SeerrResult.Success<T>>().value

class CatalogTest : FunSpec({
	test("every list answers and passes Seerr's parameter check") {
		tvTest(language = "de") {
			linked()
			val catalog = client.catalog
			catalog.trending().value().items.map { it.key.type }.toSet() shouldBe MediaType.entries.toSet()
			catalog.trending(MediaType.SERIES, window = TrendingWindow.DAY).value().items.map { it.key.type }.toSet() shouldBe
				setOf(MediaType.SERIES)
			catalog.movies().value().items.shouldNotBeEmpty()
			catalog.series().value().items.shouldNotBeEmpty()
			catalog.upcoming(MediaType.MOVIE).value().items.map { it.title } shouldBe listOf("Paper Harbour")
			catalog.upcoming(MediaType.SERIES).value().items.map { it.title } shouldBe listOf("Tidewater")
			catalog.recommendations(saltAndIron.key).value().items.shouldNotBeEmpty()
			catalog.similar(TitleKey(MediaType.SERIES, 602)).value().items.shouldNotBeEmpty()
			catalog.genres(MediaType.MOVIE).value() shouldContain Genre(18, "Drama")
			seerr.calls.last().query shouldBe mapOf("language" to "de")
		}
	}

	test("filters and sorting arrive in Seerr's words") {
		tvTest(language = "de") {
			linked()
			val filter = DiscoverFilter.ofYears(2023, 2025).copy(genreIds = setOf(80, 18), minScore = 7.0, minVotes = 100)
			val found = client.catalog.movies(MovieFilter(MovieSort.TITLE, SortDirection.ASCENDING, filter)).value()
			found.items.map { it.title } shouldBe listOf("Salt & Iron")
			seerr.calls.last().query shouldBe mapOf(
				"sortBy" to "original_title.asc",
				"genre" to "18,80",
				"primaryReleaseDateGte" to "2023-01-01",
				"primaryReleaseDateLte" to "2025-12-31",
				"voteAverageGte" to "7.0",
				"voteCountGte" to "100",
				"page" to "1",
			)
			// In this list `language` is the language a title was made in. The one of the viewer must not get in there.
			client.catalog.movies(MovieFilter(filter = DiscoverFilter(originalLanguage = "sv"))).value().items.map { it.title } shouldBe
				listOf("The Lamplighter's Year")
			client.catalog.series(SeriesFilter(SeriesSort.FIRST_AIR_DATE, filter = DiscoverFilter.ofYears(2021))).value()
				.items.map { it.title } shouldBe listOf("Northwind County")
			seerr.calls.last().query["firstAirDateGte"] shouldBe "2021-01-01"
		}
	}

	test("search finds titles and people, whatever characters are typed") {
		tvTest {
			linked()
			client.catalog.search("salt & iron").value().items.single()
				.shouldBeInstanceOf<SearchResult.Title>().title.key shouldBe saltAndIron.key
			client.catalog.search("Varga").value().items.single()
				.shouldBeInstanceOf<SearchResult.Person>().person.knownFor.shouldNotBeEmpty()
			client.catalog.search("M*A*S*H (1970): 50% [ä] + 'x'!").value().items.size shouldBe 0
			seerr.calls.last().query["query"] shouldBe "M*A*S*H (1970): 50% [ä] + 'x'!"
			val calls = seerr.calls.size
			client.catalog.search("  ").value().items.size shouldBe 0
			seerr.calls.size shouldBe calls
		}
	}

	test("a movie page has what it shows") {
		tvTest {
			linked()
			val movie = client.catalog.movie(501).value()
			movie.title shouldBe "Salt & Iron"
			movie.certification shouldBe Certification("12", "DE")
			movie.trailer?.youtubeKey shouldBe "fakeTrailer501"
			movie.cast.first() shouldBe CastMember(9001, "Ilse Varga", "Marta", "/person9001.jpg")
			movie.crew.single().job shouldBe "Director"
			movie.collection?.name shouldBe "Harbour Stories"
			movie.genres.map { it.name } shouldBe listOf("Drama", "Crime")
			movie.studios.single().name shouldBe "Gull Street Pictures"
			client.catalog.ratings(movie.key).value().run {
				rottenTomatoes?.criticsRating shouldBe "Certified Fresh"
				imdb?.score shouldBe 7.8
			}
			client.catalog.ratings(TitleKey(MediaType.SERIES, 501)).value().rottenTomatoes.shouldNotBeNull()
			// Seerr answers 404 when nobody rated a title.
			client.catalog.ratings(TitleKey(MediaType.MOVIE, 505)).value() shouldBe ExternalRatings(null, null)
		}
	}

	test("a title or person TMDB no longer has looks like a failure of Seerr") {
		tvTest {
			linked()
			fun failure(message: String) = SeerrResult.Failure(SeerrFailure.ServerError(500, message))
			client.catalog.movie(999) shouldBe failure("Unable to retrieve movie.")
			client.catalog.series(999) shouldBe failure("Unable to retrieve series.")
			client.catalog.season(501, 9) shouldBe failure("Unable to retrieve season.")
			client.catalog.person(1) shouldBe failure("Unable to retrieve person.")
		}
	}

	test("a request that failed shows on the title and on its seasons") {
		tvTest {
			linked()
			// Sonarr was out of reach at once, or only after somebody had approved.
			seerr.fail(seerr.addRequest(MAYA.id, "tv", 501, listOf(1)))
			seerr.fail(seerr.addRequest(JONAS.id, "tv", 501, listOf(2)).also(seerr::approve))
			val series = client.catalog.series(501).value()
			series.library.status shouldBe DisplayStatus.FAILED
			series.seasons.associate { it.number to it.status } shouldBe mapOf(
				0 to DisplayStatus.NOT_IN_LIBRARY, 1 to DisplayStatus.FAILED, 2 to DisplayStatus.FAILED, 3 to DisplayStatus.NOT_IN_LIBRARY,
			)
			series.library.ownRequests.single().seasons shouldBe listOf(RequestedSeason(1, RequestStatus.FAILED))
		}
	}

	test("the seasons that are missing can be requested although the series is there in part") {
		tvTest {
			linked()
			seerr.complete(seerr.addRequest(JONAS.id, "tv", 501, listOf(1)))
			seerr.addRequest(MAYA.id, "tv", 501, listOf(2))
			val series = client.catalog.series(501).value()
			series.library.status shouldBe DisplayStatus.PARTIALLY_AVAILABLE
			series.requestableSeasons().map { it.number } shouldBe listOf(0, 3)
			series.requestableSeasons(is4k = true).map { it.number } shouldBe listOf(0, 1, 2, 3)
			submit(northwind(3)).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	test("a title has a day of arrival once something of it is there") {
		tvTest {
			linked()
			val id = seerr.addRequest(MAYA.id, "movie", 501)
			client.catalog.movie(501).value().library.addedAt.shouldBeNull()
			seerr.complete(id)
			client.catalog.movie(501).value().library.addedAt.shouldNotBeNull()
		}
	}

	test("the fake always has something to come, whatever the date") {
		runTest {
			val tv = TestTv(this, seerr = FakeSeerr(now = { Instant.parse("2031-03-01T00:00:00Z") })).linked()
			for (type in MediaType.entries) tv.client.catalog.upcoming(type).value().items.shouldNotBeEmpty()
			val series = tv.client.catalog.series(501).value()
			series.nextEpisode?.airDate shouldBe LocalDate.of(2031, 3, 5)
			series.lastAirDate shouldBe LocalDate.of(2031, 2, 26)
			tv.client.close()
		}
	}

	test("a series page has seasons, episodes and the state of downloads") {
		tvTest {
			linked()
			val id = submit(northwind(1, 2)).shouldBeInstanceOf<SubmitResult.Created>().request.id
			seerr.download(id, 0.25)
			val series = client.catalog.series(501).value()
			series.numberOfSeasons shouldBe 3
			series.inProduction shouldBe true
			series.certification shouldBe Certification("TV-14", "US")
			series.nextEpisode?.season shouldBe 3
			series.networks.single().name shouldBe "Channel Fern"
			series.seasons.map { it.status } shouldBe listOf(
				DisplayStatus.NOT_IN_LIBRARY, DisplayStatus.DOWNLOADING, DisplayStatus.APPROVED, DisplayStatus.NOT_IN_LIBRARY,
			)
			series.library.status shouldBe DisplayStatus.DOWNLOADING
			series.library.downloads.single().run {
				progress shouldBe 0.25
				timeLeft shouldBe 12.minutes + 30.seconds
				season shouldBe 1
			}
			series.library.ownRequests.single().displayStatus shouldBe DisplayStatus.DOWNLOADING
			seerr.complete(id)
			client.catalog.series(501).value().library.status shouldBe DisplayStatus.PARTIALLY_AVAILABLE
			client.catalog.season(501, 2).value().episodes.size shouldBe 8
		}
	}

	test("a person with credits") {
		tvTest {
			linked()
			seerr.addRequest(JONAS.id, "movie", 501)
			val person = client.catalog.person(9001).value()
			person.name shouldBe "Ilse Varga"
			person.deathday shouldBe null
			person.cast.first { it.title.key == saltAndIron.key }.run {
				role shouldBe "Marta"
				title.status shouldBe DisplayStatus.REQUESTED
			}
			client.catalog.person(9004).value().crew.first().role shouldBe "Director"
			seerr.failNext("person/9001/combined", Fault.Answer(500, """{"message":"Unable to retrieve combined credits."}"""))
			client.catalog.person(9001) shouldBe SeerrResult.Failure(SeerrFailure.ServerError(500, "Unable to retrieve combined credits."))
		}
	}

	test("a record picked by number alone does not colour the wrong title") {
		tvTest {
			linked()
			seerr.complete(seerr.addRequest(MAYA.id, "movie", 501))
			val trending = client.catalog.trending().value().items.associateBy { it.key }
			trending.getValue(TitleKey(MediaType.MOVIE, 501)).status shouldBe DisplayStatus.AVAILABLE
			trending.getValue(TitleKey(MediaType.SERIES, 501)).status shouldBe DisplayStatus.NOT_IN_LIBRARY
		}
	}

	test("the sample library of the demo shows each kind of status") {
		tvTest {
			seerr.addSampleLibrary()
			linked()
			client.catalog.trending().value().items.map { it.status }.toSet() shouldBe setOf(
				DisplayStatus.NOT_IN_LIBRARY, DisplayStatus.AVAILABLE, DisplayStatus.PARTIALLY_AVAILABLE, DisplayStatus.DOWNLOADING,
			)
			client.catalog.movie(504).value().library.run {
				requestedByOthers shouldBe true
				ownRequests shouldBe emptyList()
				status.isRequestable shouldBe false
			}
		}
	}

	test("reading without a linked account sends nothing") {
		tvTest {
			client.connect()
			val calls = seerr.calls.size
			client.catalog.trending() shouldBe SeerrResult.Failure(SeerrFailure.NotLinked)
			client.requests.quotas() shouldBe SeerrResult.Failure(SeerrFailure.NotLinked)
			client.requests.prepare(saltAndIron) shouldBe PrepareResult.Refused(SeerrFailure.NotLinked)
			seerr.calls.size shouldBe calls
		}
	}
})
