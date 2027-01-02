package app.crackflix.tv.requests

import app.crackflix.tv.TestStrings
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.CastMember
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RequestStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.test.runTest
import app.crackflix.tv.seerr.MediaType as SeerrMediaType

class RequestMapperTests : FunSpec({
	val mapper = RequestMapper(MediaText(TestStrings))
	fun <T : Any> SeerrResult<T>.value(): T = getOrNull().shouldNotBeNull()

	test("a film and a series with the same number are different cards and pages") {
		runTest {
			RequestFixture(this).use { tv ->
				tv.link()
				tv.seerr.addToLibrary("movie", 501, jellyfinItemId = "a1")
				val movie = mapper.card(tv.client.catalog.movies().value().items.single { it.key.tmdbId == 501 })
				val series = mapper.card(tv.client.catalog.series().value().items.single { it.key.tmdbId == 501 })

				movie.id shouldBe "movie/501"
				movie.type shouldBe MediaType.Movie
				movie.status shouldBe RequestStatus.Available
				requestRouteOf(movie.id) shouldBe Route.SeerrTitle(isMovie = true, 501)

				series.id shouldBe "tv/501"
				series.type shouldBe MediaType.Series
				series.status shouldBe RequestStatus.NotInLibrary
				requestRouteOf(series.id) shouldBe Route.SeerrTitle(isMovie = false, 501)
			}
		}
	}

	test("the pill of a card says more once the details are there") {
		runTest {
			RequestFixture(this).use { tv ->
				tv.link()
				val catalog = tv.client.catalog
				val card = mapper.card(catalog.series().value().items.single { it.key.tmdbId == 501 })
				card.reflection?.facts?.shouldContainExactly("2021")

				val pill = mapper.pill(catalog.series(501).value(), catalog.ratings(TitleKey(SeerrMediaType.SERIES, 501)).getOrNull())
				pill.id shouldBe card.id
				// It is still being made.
				pill.facts.first() shouldBe "2021–"
				pill.facts shouldContain "3 seasons"
				pill.facts.last() shouldBe "Crime · Drama"
				pill.chips shouldContain MetaChip.Tmdb("84%")
				pill.chips.last() shouldBe MetaChip.Status(RequestStatus.NotInLibrary)
			}
		}
	}

	test("a title nobody has rated has no score") {
		mapper.scores(voteAverage = 0.0).isEmpty() shouldBe true
		mapper.scores(voteAverage = null).isEmpty() shouldBe true
	}

	test("people without a character or a picture") {
		val card = mapper.card(CastMember(9001, "Ilse Varga", character = "", profilePath = null))
		card.id shouldBe "person/9001"
		card.meta shouldBe null
		card.art?.url shouldBe null
		requestRouteOf(card.id) shouldBe Route.SeerrPerson(9001)
	}

	test("cards of the library lead nowhere on the request server") {
		requestRouteOf("0b1c2d3e-0000-0000-0000-000000000001") shouldBe null
		requestRouteOf("movie/abc") shouldBe null
		requestRouteOf("genre/18") shouldBe null
	}

	test("a page knows what to do about every failure") {
		SeerrFailure.Access(AccessProblem.Down(503)).requestProblem shouldBe RequestProblem.Offline
		SeerrFailure.Access(AccessProblem.NotSeerr).requestProblem shouldBe RequestProblem.NoAccess
		SeerrFailure.SessionExpired.requestProblem shouldBe RequestProblem.NoAccess
		SeerrFailure.ProfileChanged.requestProblem shouldBe RequestProblem.NoAccess
		SeerrFailure.NotFound.requestProblem shouldBe RequestProblem.Missing
		SeerrFailure.UnexpectedAnswer.requestProblem shouldBe RequestProblem.Failed
	}
})
