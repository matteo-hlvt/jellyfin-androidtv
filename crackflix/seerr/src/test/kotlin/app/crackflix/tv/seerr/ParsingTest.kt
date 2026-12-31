package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.parse.DetailsParser
import app.crackflix.tv.seerr.parse.Node
import app.crackflix.tv.seerr.parse.TitleParser
import app.crackflix.tv.seerr.parse.asNode
import app.crackflix.tv.seerr.parse.parseIdentity
import app.crackflix.tv.seerr.parse.parseQuotas
import app.crackflix.tv.seerr.parse.parseRatings
import app.crackflix.tv.seerr.parse.parseSettings
import app.crackflix.tv.seerr.parse.parseStandaloneRequest
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import kotlinx.serialization.json.Json
import java.time.LocalDate

private fun node(json: String): Node = checkNotNull(Json.parseToJsonElement(json).asNode())
private val details = DetailsParser(MAYA.id, "DE")

class ParsingTest : FunSpec({
	test("a title with nothing but its number and name is a title") {
		val title = TitleParser.title(node("""{"id":5,"mediaType":"movie","title":"X"}""")).shouldNotBeNull()
		title.status shouldBe DisplayStatus.NOT_IN_LIBRARY
		title.year.shouldBeNull()
		title.genreIds shouldBe emptyList()
	}

	test("wrong types, nulls and unknown fields cost the field and not the page") {
		val list = node(
			"""{"page":1,"totalPages":"3","totalResults":null,"future":{"a":[1]},"results":[
			{"id":1,"mediaType":"movie","title":"A","releaseDate":"","voteAverage":"high","posterPath":null,"genreIds":[1,"x",null,2]},
			{"id":2,"mediaType":"hologram","title":"B"}, {"id":null,"mediaType":"movie","title":"C"}, {"mediaType":"tv"}, null, 7, "text",
			{"id":3,"mediaType":"tv","name":"D","firstAirDate":"2024-13-45","mediaInfo":{"status":99}},
			{"id":4,"mediaType":"tv","name":"E","firstAirDate":"2024-05-06T00:00:00Z","mediaInfo":"soon"}]}"""
		)
		val page = TitleParser.page(list) { TitleParser.title(it) }.shouldNotBeNull()
		page.items.map { it.title } shouldBe listOf("A", "D", "E")
		page.totalPages shouldBe 3
		page.items[0].genreIds shouldBe listOf(1, 2)
		page.items[0].voteAverage.shouldBeNull()
		page.items[1].date.shouldBeNull()
		page.items[1].status shouldBe DisplayStatus.UNKNOWN
		page.items[2].date shouldBe LocalDate.of(2024, 5, 6)
		page.items[2].status shouldBe DisplayStatus.UNKNOWN
		TitleParser.page(node("""{"message":"x"}""")) { TitleParser.title(it) }.shouldBeNull()
	}

	test("the record of another title with the same number is not believed") {
		fun status(media: String) = TitleParser.title(node("""{"id":5,"mediaType":"tv","name":"X","mediaInfo":$media}"""))?.status
		status("""{"mediaType":"movie","tmdbId":5,"status":5}""") shouldBe DisplayStatus.UNKNOWN
		status("""{"mediaType":"tv","tmdbId":6,"status":5}""") shouldBe DisplayStatus.UNKNOWN
		status("""{"mediaType":"tv","tmdbId":5,"status":5}""") shouldBe DisplayStatus.AVAILABLE
	}

	test("details survive with everything optional left out") {
		val movie = details.movie(node("""{"id":5,"title":"X","credits":null,"releases":{},"keywords":[]}""")).shouldNotBeNull()
		movie.library.status shouldBe DisplayStatus.NOT_IN_LIBRARY
		movie.certification.shouldBeNull()
		movie.trailer.shouldBeNull()
		details.series(node("""{"id":5,"name":"X","seasons":[{"seasonNumber":1},{"name":"no number"}]}""")).shouldNotBeNull()
			.seasons.single().status shouldBe DisplayStatus.NOT_IN_LIBRARY
		details.movie(node("""{"title":"X"}""")).shouldBeNull()
	}

	test("the age rating is the viewer's, else the American one, else none") {
		fun rating(country: String?, releases: String) =
			DetailsParser(1, country).movie(node("""{"id":5,"title":"X","releases":{"results":$releases}}"""))?.certification
		val both = """[{"iso_3166_1":"US","release_dates":[{"certification":"R"}]},
			{"iso_3166_1":"DE","release_dates":[{"certification":""},{"certification":"16"}]}]"""
		rating("de", both) shouldBe Certification("16", "DE")
		rating("FR", both) shouldBe Certification("R", "US")
		rating(null, both) shouldBe Certification("R", "US")
		rating("DE", """[{"iso_3166_1":"DE","release_dates":[{"certification":""}]}]""").shouldBeNull()
	}

	test("requests of others are counted and not named") {
		val movie = details.movie(
			node(
				"""{"id":5,"title":"X","mediaInfo":{"mediaType":"movie","tmdbId":5,"status":1,"requests":[
				{"id":1,"status":3,"requestedBy":{"id":${JONAS.id},"displayName":"Jonas"}},
				{"id":2,"status":2,"is4k":true,"requestedBy":{"id":${JONAS.id},"displayName":"Jonas"}},
				{"id":3,"status":3,"requestedBy":{"id":${MAYA.id},"displayName":"Maya"},"createdAt":"2026-01-01T10:00:00.000Z"}]}}"""
			)
		).shouldNotBeNull()
		movie.library.ownRequests.map { it.id } shouldBe listOf(3)
		movie.library.requestedByOthers shouldBe true
		movie.library.status shouldBe DisplayStatus.DECLINED
		movie.toString() shouldNotContain "Jonas"
	}

	test("a refusal for somebody else does not show") {
		details.movie(
			node("""{"id":5,"title":"X","mediaInfo":{"status":1,"requests":[{"id":1,"status":3,"requestedBy":{"id":${JONAS.id}}}]}}""")
		)?.library?.status shouldBe DisplayStatus.NOT_IN_LIBRARY
	}

	test("status per season") {
		val series = details.series(
			node(
				"""{"id":5,"name":"X","seasons":[{"seasonNumber":1},{"seasonNumber":2},{"seasonNumber":3},
				{"seasonNumber":4},{"seasonNumber":5}],
				"mediaInfo":{"status":4,"seasons":[{"seasonNumber":1,"status":5},{"seasonNumber":2,"status":3},
				{"seasonNumber":3,"status":3}],
				"downloadStatus":[{"size":100,"sizeLeft":25,"episode":{"seasonNumber":2,"episodeNumber":3}}],
				"requests":[{"id":1,"status":1,"seasons":[{"seasonNumber":4,"status":1}],"requestedBy":{"id":${JONAS.id}}}]}}"""
			)
		).shouldNotBeNull()
		series.seasons.map { it.status } shouldBe listOf(
			DisplayStatus.AVAILABLE, DisplayStatus.DOWNLOADING, DisplayStatus.APPROVED, DisplayStatus.REQUESTED,
			DisplayStatus.NOT_IN_LIBRARY,
		)
		series.library.downloads.single().progress shouldBe 0.75
	}

	test("a season pack counts once, and every download by its size") {
		fun file(id: String, size: Long, left: Long, episode: Int) =
			"""{"downloadId":$id,"size":$size,"sizeLeft":$left,"episode":{"seasonNumber":1,"episodeNumber":$episode}}"""
		val pack = (1..10).map { file("\"pack\"", size = 3000, left = 3000, episode = it) }
		val single = listOf(file("\"single\"", size = 1000, left = 0, episode = 11))
		fun downloads(files: List<String>) = details.series(
			node("""{"id":5,"name":"X","seasons":[],"mediaInfo":{"status":3,"downloadStatus":${files.joinToString(",", "[", "]")}}}""")
		)!!.library.downloads

		downloads(pack + single) shouldHaveSize 11
		downloads(pack + single).total() shouldBe DownloadTotal(4000, .25)
		downloads(listOf(file("null", 100, 50, 1), file("null", 100, 0, 2))).total() shouldBe DownloadTotal(200, .75)
		downloads(emptyList()).total().shouldBeNull()
	}

	test("a season of a declined request may be requested again") {
		details.series(
			node(
				"""{"id":5,"name":"X","seasons":[{"seasonNumber":1}],"mediaInfo":{"status":1,"seasons":[{"seasonNumber":1,"status":1}],
				"requests":[{"id":1,"status":3,"seasons":[{"seasonNumber":1,"status":1}],"requestedBy":{"id":${MAYA.id}}}]}}"""
			)
		)?.seasons?.single()?.status shouldBe DisplayStatus.DECLINED
	}

	test("a request without a title or with unknown values is kept, one without a number is not") {
		val request = parseStandaloneRequest(node("""{"id":9,"status":42,"requestedBy":{"id":1}}""")).shouldNotBeNull()
		request.title.shouldBeNull()
		request.status shouldBe RequestStatus.UNKNOWN
		request.displayStatus shouldBe DisplayStatus.UNKNOWN
		request.cancellable shouldBe false
		parseStandaloneRequest(node("""{"status":1}""")).shouldBeNull()
	}

	test("quotas: zero means none") {
		val quotas = parseQuotas(
			node("""{"movie":{"days":7,"limit":0,"used":0,"restricted":false},
				"tv":{"days":0,"limit":5,"used":4,"remaining":1,"restricted":false}}""")
		).shouldNotBeNull()
		quotas.movies shouldBe Quota(limit = null, days = 7, used = 0, remaining = null, restricted = false)
		quotas.movies.allows(100) shouldBe true
		quotas.seasons.days.shouldBeNull()
		quotas.seasons.allows(1) shouldBe true
		quotas.seasons.allows(2) shouldBe false
		parseQuotas(node("{}")).shouldBeNull()
	}

	test("identity needs a number; the Jellyfin id is normalised or missing") {
		parseIdentity(node("""{"displayName":"X"}""")).shouldBeNull()
		parseIdentity(node("""{"id":0}""")).shouldBeNull()
		parseIdentity(node("""{"id":3,"jellyfinUserId":null}""")).shouldNotBeNull().jellyfinUserId.shouldBeNull()
		parseIdentity(node("""{"id":3,"jellyfinUserId":"${maya.userId}"}"""))?.jellyfinUserId shouldBe MAYA.jellyfinUserId
	}

	test("permissions follow Seerr's bits") {
		val standard = Permissions(32)
		standard.mayRequest(MediaType.MOVIE, is4k = false) shouldBe true
		standard.mayRequest(MediaType.SERIES, is4k = true) shouldBe false
		standard.isAutoApproved(MediaType.MOVIE, is4k = false) shouldBe false
		standard.mayChooseService shouldBe false
		Permissions(262144).run { mayRequest(MediaType.MOVIE, false) to mayRequest(MediaType.SERIES, false) } shouldBe (true to false)
		Permissions(2).granted shouldBe Permission.entries.toSet()
		Permissions(16).isAutoApproved(MediaType.SERIES, is4k = true) shouldBe true
		Permissions(0).granted shouldBe emptySet()
		Permissions(1L shl 40).granted shouldBe emptySet()
	}

	test("settings and ratings take what is there") {
		parseSettings(node("""{"initialized":true}""")).shouldNotBeNull().mediaServerType shouldBe MediaServerType.UNKNOWN
		parseSettings(node("""{"status":"ok"}""")).shouldBeNull()
		parseRatings(node("""{"imdb":{"criticsScore":7.5}}"""), MediaType.MOVIE) shouldBe ExternalRatings(null, ImdbRating(7.5, null, null))
		parseRatings(node("""{"criticsScore":88}"""), MediaType.SERIES).rottenTomatoes?.criticsScore shouldBe 88
		parseRatings(node("{}"), MediaType.MOVIE) shouldBe ExternalRatings(null, null)
	}

	test("a season that is finished stays so when the rest of its request fails") {
		details.series(
			node(
				"""{"id":5,"name":"X","seasons":[{"seasonNumber":1},{"seasonNumber":2}],
				"mediaInfo":{"status":3,"seasons":[{"seasonNumber":1,"status":5}],"requests":[{"id":1,"status":4,
				"seasons":[{"seasonNumber":1,"status":5},{"seasonNumber":2,"status":2}],"requestedBy":{"id":${MAYA.id}}}]}}"""
			)
		).shouldNotBeNull().seasons.map { it.status } shouldBe listOf(DisplayStatus.AVAILABLE, DisplayStatus.FAILED)
	}

	test("image addresses are built from TMDB file names, or are TVDB's own") {
		val still = "https://artworks.thetvdb.com/banners/v4/episode/1/screencap/a-b_1.jpg"
		TmdbImages.still(still) shouldBe still
		TmdbImages.poster("/abc.jpg") shouldBe "https://image.tmdb.org/t/p/w342/abc.jpg"
		TmdbImages.backdrop("/abc.jpg", TmdbImages.Backdrop.ORIGINAL) shouldBe "https://image.tmdb.org/t/p/original/abc.jpg"
		listOf(null, "", "abc.jpg", "/../x.jpg", "//evil.example.com/a.jpg", "https://evil.example.com/a.jpg",
			"https://artworks.thetvdb.com.example.com/a.jpg", "https://artworks.thetvdb.com/../a.jpg", "http://artworks.thetvdb.com/a.jpg",
			"https://artworks.thetvdb.com/a.jpg?b=c", "https://artworks.thetvdb.com@example.com/a.jpg",
		).forEach {
			TmdbImages.portrait(it).shouldBeNull()
		}
	}
})
