package app.crackflix.tv.requests.section

import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.anna
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.TestStrings
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.seerr.browse.RequestFilter
import app.crackflix.tv.ui.seerr.browse.RequestQuota
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import app.crackflix.tv.ui.theme.ChipTone
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.Duration
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrViewModelTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun onTv(block: suspend TestScope.(Section) -> Unit) = runTest {
		RequestFixture(this).use { block(Section(this, it)) }
	}

	val rowPaths = listOf("discover/trending", "discover/movies", "discover/tv", "discover/movies/upcoming", "discover/tv/upcoming")

	test("Discover loads the rows on screen, and the others when focus comes near") {
		onTv { section ->
			val page = section.openLinked()
			section.seerr.calls.map { it.path } shouldContainExactly rowPaths.take(3)
			page.rows.map { it.isLoading } shouldContainExactly listOf(false, false, false, true, true)
			page.rows.first().cards.map { it.type } shouldContain MediaType.Series

			page.list!!.onFocus(page.rows[2].cards.first().id)
			settle()
			section.seerr.calls.map { it.path }.filter { it.startsWith("discover") } shouldContainExactly rowPaths
			page.rows.last().cards.map { it.title } shouldContainExactly listOf("Tidewater")
		}
	}

	test("a row that fails is left out and comes back with the next visit") {
		onTv { section ->
			section.tv.link()
			section.seerr.failNext("discover/movies", Fault.Answer(500, "{}"))
			val page = section.open()
			page.rows.map { it.id } shouldContainExactly listOf("trending", "popular-shows", "upcoming-movies", "upcoming-shows")
			page.onHide()
			page.onShow()
			settle()
			page.rows[1].id shouldBe "popular-movies"
		}
	}

	test("the rows below others that fail do not wait forever") {
		onTv { section ->
			section.tv.link()
			section.seerr.failNext("discover/movies", Fault.Answer(500, "{}"))
			section.seerr.failNext("discover/tv", Fault.Answer(500, "{}"))
			val page = section.open()
			page.list!!.onFocus(page.rows.first().cards.first().id)
			settle()
			page.rows.map { it.id to it.isLoading } shouldContainExactly
				listOf("trending" to false, "upcoming-movies" to false, "upcoming-shows" to false)
		}
	}

	test("without a network the page says so, and trying again helps") {
		onTv { section ->
			section.tv.link()
			repeat(3) { section.seerr.failNext("discover", Fault.NoConnection) }
			val page = section.open()
			page.state.value.access shouldBe SeerrAccess.Ready
			page.state.value.listing.content shouldBe BrowseContent.Offline
			page.state.value.connection?.tone shouldBe ChipTone.Amber
			page.reload()
			settle()
			page.rows.first().cards.isEmpty() shouldBe false
		}
	}

	test("a refresh that fails keeps what is on screen") {
		onTv { section ->
			val page = section.openLinked()
			val before = page.rows
			section.clock.advance(Duration.ofMinutes(6))
			repeat(3) { section.seerr.failNext("discover", Fault.NoConnection) }
			page.onHide()
			page.onShow()
			settle()
			page.rows shouldBe before
			page.state.value.connection?.text shouldBe "Offline"
		}
	}

	test("loads again only after a while or after something was requested") {
		onTv { section ->
			val page = section.openLinked()
			section.seerr.clearRecords()
			page.onHide()
			page.onShow()
			settle()
			section.seerr.calls.shouldBeEmpty()

			section.seerr.addRequest(AnnasAccount, "movie", 502)
			page.onHide()
			section.tv.server.onChange()
			settle()
			section.seerr.calls.shouldBeEmpty()
			page.onShow()
			settle()
			page.rows.first().cards.first { it.title == "Nightjar" }.status shouldBe RequestStatus.Requested
		}
	}

	test("something else answers in the middle, and the section finds out") {
		onTv { section ->
			val page = section.openLinked()
			section.seerr.failNext("discover/movies", Fault.Answer(200, "Welcome"))
			page.onSelectTab(SeerrTab.Movies)
			settle()
			page.state.value.access shouldBe SeerrAccess.Ready
			page.state.value.listing.content shouldBe BrowseContent.Failed()

			section.seerr.failNext("discover/movies", Fault.Answer(200, "Welcome"))
			section.seerr.mediaServerType = 1
			page.reload()
			settle()
			page.state.value.access shouldBe SeerrAccess.Unusable
		}
	}

	test("says how fast the server answers, and changes that only when a tab was loaded") {
		onTv { section ->
			section.tv.answerTime.value = 48.milliseconds
			val page = section.openLinked()
			page.state.value.connection?.text shouldBe "Online · 48 ms"
			section.tv.answerTime.value = 90.milliseconds
			runCurrent()
			page.state.value.connection?.text shouldBe "Online · 48 ms"
			page.onSelectTab(SeerrTab.Movies)
			settle()
			page.state.value.connection?.text shouldBe "Online · 90 ms"
		}
	}

	test("the demo says that it is one") {
		onTv { section ->
			section.tv.link()
			val demo = RequestServer(section.tv.client, backgroundScope, isDemo = true)
			Section(this, section.tv, demo).open().state.value.connection?.text shouldBe "Demo"
		}
	}

	test("the pill has the details after a rest, and other ratings after that") {
		onTv { section ->
			val page = section.openLinked(SeerrTab.Movies)
			page.list!!.onFocus("movie/503")
			runCurrent()
			section.calls("movie/503").shouldBeEmpty()
			page.list!!.onFocus("movie/501")
			settle()
			section.calls("movie/503").shouldBeEmpty()
			section.calls("movie/501/ratingscombined") shouldHaveSize 1
			val details = page.state.value.listing.details!!
			details.title shouldBe "Salt & Iron"
			details.facts shouldContain "Drama · Crime"
			details.chips.filterIsInstance<MetaChip.Stars>() shouldHaveSize 1
			page.list!!.routeOf("movie/501") shouldBe Route.SeerrTitle(isMovie = true, 501)
		}
	}

	test("the pill keeps its details when another order starts with the same title") {
		onTv { section ->
			val page = section.openLinked(SeerrTab.Movies)
			page.list!!.onFocus("movie/501")
			settle()
			val sort = page.state.value.listing.sort!!
			page.onSort(sort.copy(isDescending = false))
			page.list!!.onFocus("movie/501")
			settle()
			page.state.value.listing.details?.id shouldBe "movie/501"
		}
	}

	test("orders are sensible, and a profile finds its own again") {
		onTv { section ->
			val page = section.openLinked(SeerrTab.Movies)
			section.calls("discover/movies").single().query["sortBy"] shouldBe "popularity.desc"
			page.state.value.listing.legend shouldBe "All movies · sorted by popularity (highest first)"
			val sort = page.state.value.listing.sort!!
			sort.fields.map { it.label } shouldContainExactly listOf("Popularity", "Release date", "TMDB score", "Title")

			during(page) { page.onSort(sort.by("score")) }.map { it.listing.content } shouldContain BrowseContent.Loading
			section.calls("discover/movies").last().query.run {
				get("sortBy") shouldBe "vote_average.desc"
				get("voteCountGte") shouldBe "300"
			}
			page.state.value.listing.legend!! shouldContain "Movies with at least 300 ratings"

			page.onSort(sort.by("released"))
			settle()
			section.calls("discover/movies").last().query["primaryReleaseDateLte"] shouldBe "2026-05-23"

			val again = section.open(SeerrTab.Movies)
			again.state.value.listing.sort!!.selected shouldBe "released"
			section.open(SeerrTab.Shows).state.value.listing.sort!!.run {
				selected shouldBe "popularity"
				fields.map { it.id } shouldContainExactly listOf("popularity", "released", "score")
			}
		}
	}

	test("filters go to the server and are forgotten with the page") {
		onTv { section ->
			val page = section.openLinked(SeerrTab.Movies)
			var filter = page.state.value.listing.filter!!
			fun choose(group: String, choice: String) {
				filter = filter.with(filter.groups.first { it.id == group }.choose(choice))
				page.onFilter(filter)
			}
			choose("genre", "80")
			choose("year", "2020-2029")
			choose("score", "7")
			choose("language", "en")
			settle()
			// Only the last of the four is looked at to its end.
			section.calls("discover/movies").last().query.run {
				get("genre") shouldBe "80"
				get("primaryReleaseDateGte") shouldBe "2020-01-01"
				get("primaryReleaseDateLte") shouldBe "2029-12-31"
				get("voteAverageGte") shouldBe "7.0"
				get("voteCountGte") shouldBe "50"
				get("language") shouldBe "en"
			}
			page.titles shouldContainExactly listOf("Salt & Iron")
			page.state.value.listing.filter!!.run {
				activeCount shouldBe 4
				resultCount shouldBe 1
			}
			section.open(SeerrTab.Movies).state.value.listing.filter!!.activeCount shouldBe 0
		}
	}

	test("a late page of the last order does not end up in the new one") {
		onTv { section ->
			val page = section.openLinked(SeerrTab.Movies)
			page.reload()
			runCurrent()
			page.onFilter(page.state.value.listing.filter!!.run { with(groups.first { it.id == "genre" }.choose("35")) })
			settle()
			page.titles shouldContainExactly listOf("Paper Harbour")
		}
	}

	test("tabs keep what they loaded") {
		onTv { section ->
			val page = section.openLinked(SeerrTab.Movies)
			during(page) { page.onSelectTab(SeerrTab.Shows) }.first { it.selectedTab == SeerrTab.Shows }.listing.content shouldBe
				BrowseContent.Loading
			section.seerr.clearRecords()
			page.onSelectTab(SeerrTab.Movies)
			settle()
			page.titles.size shouldBe 5
			section.seerr.calls.shouldBeEmpty()
		}
	}

	test("my requests are only mine, newest first, with when and what for") {
		onTv { section ->
			val movie = section.seerr.addRequest(AnnasAccount, "movie", 502)
			section.seerr.addRequest(BramsAccount, "movie", 503)
			val series = section.seerr.addRequest(AnnasAccount, "tv", 501, listOf(1, 2))
			val page = section.openLinked(SeerrTab.Requests)
			page.titles shouldContainExactly listOf("Northwind County", "Nightjar")
			page.cards.map { it!!.id } shouldContainExactly listOf("$series", "$movie")
			page.state.value.requestDetails.getValue("$series").seasons shouldContainExactly listOf(1, 2)
			page.list!!.routeOf("$series") shouldBe Route.SeerrTitle(isMovie = false, 501, request = series)

			page.list!!.onFocus("$movie")
			settle()
			page.state.value.listing.details!!.run {
				id shouldBe "$movie"
				chips.last() shouldBe MetaChip.Status(RequestStatus.Requested)
			}
		}
	}

	test("every request is under the filter where somebody looks for it") {
		onTv { section ->
			val seerr = section.seerr
			fun request(id: Int) = seerr.addRequest(AnnasAccount, "movie", id)
			request(501)
			request(502).also(seerr::decline)
			request(503).also(seerr::complete)
			request(504).also { seerr.download(it, .42) }
			request(505).also(seerr::fail)
			seerr.addRequest(AnnasAccount, "tv", 602, listOf(1)).also(seerr::approve)
			val page = section.openLinked(SeerrTab.Requests)
			page.cards shouldHaveSize 6
			section.seerr.clearRecords()

			fun under(filter: RequestFilter): List<String?> {
				page.list!!.onRequestFilter(filter)
				settle()
				page.state.value.requestFilter shouldBe filter
				return page.titles
			}
			under(RequestFilter.Pending) shouldContainExactly listOf("Salt & Iron")
			under(RequestFilter.Declined) shouldContainExactly listOf("Nightjar")
			under(RequestFilter.Available) shouldContainExactly listOf("The Lamplighter's Year")
			under(RequestFilter.Downloading) shouldContainExactly listOf("Orbit Nine")
			page.cards.single()!!.reflection!!.facts shouldContain "42% downloaded"
			under(RequestFilter.Approved) shouldContainExactly listOf("The Quiet Exchange", "Paper Harbour")
			section.seerr.calls.shouldBeEmpty()
		}
	}

	test("a season that was approved is not there because another one is") {
		onTv { section ->
			section.seerr.complete(section.seerr.addRequest(BramsAccount, "tv", 602, listOf(1)))
			section.seerr.approve(section.seerr.addRequest(AnnasAccount, "tv", 602, listOf(2)))
			val page = section.openLinked(SeerrTab.Requests)
			page.cards.single()!!.status shouldBe RequestStatus.Approved
			page.list!!.onRequestFilter(RequestFilter.Available)
			settle()
			page.cards.shouldBeEmpty()
		}
	}

	test("one visit asks once for each page of requests") {
		onTv { section ->
			repeat(50) { section.seerr.addRequest(AnnasAccount, "movie", 501 + it % 5) }
			section.openLinked(SeerrTab.Requests).cards.take(40).forEach { it.shouldNotBeNull() }
			section.calls("request").map { it.query["skip"] } shouldContainExactly listOf("0", "20")
		}
	}

	test("the share that has arrived is rounded down, as on the page of the title") {
		onTv { section ->
			section.seerr.download(section.seerr.addRequest(AnnasAccount, "movie", 502), .429)
			section.openLinked(SeerrTab.Requests).cards.single()!!.reflection!!.facts shouldContain "42% downloaded"
		}
	}

	test("my requests follow a download while somebody watches, once a minute and no longer") {
		onTv { section ->
			val request = section.seerr.addRequest(AnnasAccount, "movie", 502)
			section.seerr.download(request, .42)
			val page = section.openLinked(SeerrTab.Requests)
			fun pass(minutes: Int) = repeat(minutes) {
				section.clock.advance(Duration.ofMinutes(1))
				advanceTimeBy(1.minutes)
				runCurrent()
			}
			page.cards.single()!!.reflection!!.facts shouldContain "42% downloaded"
			section.seerr.clearRecords()
			section.seerr.download(request, .43)
			val states = during(page) { pass(3) }
			page.cards.single()!!.reflection!!.facts shouldContain "43% downloaded"
			states.forEach { (it.listing.content as BrowseContent.Items).library.items.single().shouldNotBeNull() }
			section.seerr.calls.map { it.path } shouldContainExactly List(3) { "request" }

			// Coming back from the page of the title, which has seen the end of it.
			page.onHide()
			section.seerr.clearRecords()
			pass(3)
			section.seerr.calls.shouldBeEmpty()
			section.seerr.complete(request)
			page.onShow()
			runCurrent()
			page.cards.single()!!.status shouldBe RequestStatus.Available
			section.seerr.clearRecords()
			pass(30)
			section.seerr.calls.shouldBeEmpty()
		}
	}

	test("following a request does not ask for those before it") {
		onTv { section ->
			repeat(45) { section.seerr.addRequest(AnnasAccount, "movie", 501 + it % 5).also(section.seerr::complete) }
			val request = section.seerr.addRequest(AnnasAccount, "tv", 602, listOf(1))
			val page = section.openLinked(SeerrTab.Requests)
			page.list!!.onShow(30..45)
			advanceTimeBy(1.seconds)
			section.seerr.clearRecords()
			fun pass() {
				section.clock.advance(Duration.ofMinutes(1))
				advanceTimeBy(1.minutes)
			}
			pass()
			section.calls("request").map { it.query["skip"] } shouldContainExactly listOf("0")

			// One more, made elsewhere, moves all the others.
			val before = page.cards.map { it!!.id }
			val newest = section.seerr.addRequest(AnnasAccount, "movie", 502)
			pass()
			page.cards.map { it!!.id } shouldContainExactly listOf("$newest") + before
			before shouldContain "$request"
			page.onHide()
		}
	}

	test("requests further down arrive once the network is back, without a press") {
		onTv { section ->
			repeat(50) { section.seerr.addRequest(AnnasAccount, "movie", 501 + it % 5).also(section.seerr::complete) }
			val page = section.openLinked(SeerrTab.Requests)
			section.seerr.failNext("request", Fault.NoConnection)
			page.list!!.onShow(30..49)
			runCurrent()
			page.cards[45].shouldBeNull()
			settle()
			page.cards.forEach { it.shouldNotBeNull() }
		}
	}

	test("a filter looks through all pages, and a long list has its whole length") {
		onTv { section ->
			val declined = section.seerr.addRequest(AnnasAccount, "movie", 502).also(section.seerr::decline)
			repeat(50) { section.seerr.addRequest(AnnasAccount, "tv", 602, listOf(1)) }
			val page = section.openLinked(SeerrTab.Requests)
			page.cards shouldHaveSize 51
			page.cards.count { it != null } shouldBe 40
			val shown = during(page) { page.list!!.onRequestFilter(RequestFilter.Declined) }
			shown.first { it.requestFilter == RequestFilter.Declined }.listing.content shouldBe BrowseContent.Loading
			page.cards.map { it!!.id } shouldContainExactly listOf("$declined")
		}
	}

	test("a filter that cannot look through everything does not claim there is nothing") {
		onTv { section ->
			repeat(50) { section.seerr.addRequest(AnnasAccount, "tv", 602, listOf(1)) }
			val page = section.openLinked(SeerrTab.Requests)
			section.seerr.failNext("request", Fault.NoConnection)
			page.list!!.onRequestFilter(RequestFilter.Declined)
			runCurrent()
			page.state.value.listing.content shouldBe BrowseContent.Offline
			page.reload()
			settle()
			page.cards.shouldBeEmpty()
		}
	}

	test("shows what is left when there are limits, and nothing when there are none") {
		onTv { section ->
			section.openLinked(SeerrTab.Requests).state.value.quotas.shouldBeEmpty()
			section.tv.setAccount(AnnasAccount, anna) { copy(movieLimit = 3) }
			section.seerr.addRequest(AnnasAccount, "movie", 502)
			section.open(SeerrTab.Requests).state.value.quotas shouldContainExactly listOf(RequestQuota(MediaType.Movie, 2, 3, 7))
		}
	}

	test("a request without a title is still there") {
		onTv { section ->
			section.seerr.addRequest(AnnasAccount, "movie", 502)
			section.seerr.failNext("movie/502", Fault.Answer(500, "{}"))
			val page = section.openLinked(SeerrTab.Requests)
			page.titles shouldContainExactly listOf("Unknown title")
			page.onHide()
			during(page) { page.onShow() }.forEach { state ->
				(state.listing.content as BrowseContent.Items).library.items.single().shouldNotBeNull()
			}
			page.titles shouldContainExactly listOf("Nightjar")
		}
	}

	test("a row that could not grow does so once the network is back") {
		onTv { section ->
			section.seerr.fillCatalog(40)
			val page = section.openLinked()
			section.seerr.failNext("discover/trending", Fault.NoConnection)
			page.list!!.onRowEnd("trending")
			runCurrent()
			page.rows.first().cards shouldHaveSize 20
			settle()
			page.rows.first().cards shouldHaveSize 40
		}
	}

	test("a row grows at its end and skips pages that only repeat") {
		runTest {
			RequestFixture(this).use { tv ->
				val asked = mutableListOf<Int>()
				val mapper = RequestMapper(MediaText(TestStrings))
				val row = DiscoverRow("row", "Row") { page ->
					asked += page
					val ids = when (page) {
						1 -> 1..20
						2 -> 5..20
						else -> 21..30
					}
					SeerrResult.Success(Page(ids.map { title(it) }, page, 3, 60))
				}
				val rows = DiscoverRows(backgroundScope, listOf(row), PillDetails(tv.client.catalog, mapper), mapper)
				rows.load().shouldBeNull()
				rows.onRowEnd("row")
				rows.onRowEnd("row")
				runCurrent()
				asked shouldContainExactly listOf(1, 2, 3)
				(rows.content.value.listing.content as BrowseContent.Rows).rows.single().cards.map { it.id } shouldContainExactly
					(1..30).map { "movie/$it" }
				rows.onRowEnd("row")
				runCurrent()
				asked shouldHaveSize 3
			}
		}
	}
})
