package app.crackflix.tv.item

import app.crackflix.tv.TestStrings
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.RequestStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.sdk.model.api.BaseItemKind
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** What the request server adds to the pages of the library. */
@OptIn(ExperimentalCoroutinesApi::class)
class DiscoveryTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun withServer(block: suspend TestScope.(RequestFixture) -> Unit) = runTest { RequestFixture(this).use { block(it) } }

	/** Lets everything be answered, also what does not belong to a page. */
	fun TestScope.settle() {
		advanceTimeBy(5.seconds)
		runCurrent()
	}

	fun TestScope.page(tv: RequestFixture, kind: BaseItemKind, tmdb: Int) =
		TestItemPage(Route.Item(id(10), kind), requests = tv.server, requestScope = backgroundScope).apply {
			val shown = if (kind == BaseItemKind.MOVIE) movie(10) else item(10, kind)
			library.onItem = { shown.copy(providerIds = mapOf("Tmdb" to "$tmdb")) }
		}

	test("a movie leads to others, with their type and status") {
		withServer { tv ->
			tv.link()
			tv.seerr.addRequest(AnnasAccount, "movie", 502)
			val page = page(tv, BaseItemKind.MOVIE, 501).show()
			settle()
			val row = page.movie.rows.last()
			row.title shouldBe "Discover"
			row.cards.map { Triple(it.id, it.type, it.status) }.first() shouldBe Triple("movie/502", MediaType.Movie, RequestStatus.Requested)
			row.cards shouldHaveSize 4
			page.viewModel.onCard(row, row.cards.first())
			settle()
			page.events shouldContainExactly listOf(ItemEvent.OpenPage(Route.SeerrTitle(isMovie = true, 502)))
		}
	}

	test("without a connection there is no row, no hint and only one attempt") {
		withServer { tv ->
			val page = page(tv, BaseItemKind.MOVIE, 501).show()
			settle()
			page.movie.rows.last().cards.shouldBeEmpty()
			val calls = tv.seerr.calls.size
			page.viewModel.retry()
			settle()
			tv.seerr.calls shouldHaveSize calls
			page.events.shouldBeEmpty()

			// Connecting in the meantime counts at once.
			tv.link()
			page.viewModel.retry()
			settle()
			page.movie.rows.last().cards shouldHaveSize 4
		}
	}

	test("a page that closes too early costs the next one nothing") {
		withServer { tv ->
			tv.link()
			val shown = ItemDetails(BaseItemKind.MOVIE, movie(10).copy(providerIds = mapOf("Tmdb" to "501")))
			tv.seerr.down = 502
			tv.client.connect()
			tv.seerr.down = null
			tv.client.state.value.shouldBeInstanceOf<SeerrState.Unavailable>()
			val discovery = Discovery(tv.server, QuietRequestAccess(tv.server, backgroundScope), RequestMapper(MediaText(TestStrings)))
			val first = launch(start = CoroutineStart.UNDISPATCHED) { discovery.load(shown) }
			first.cancel()
			discovery.load(shown)?.titles.orEmpty() shouldHaveSize 4
		}
	}

	test("the row leaves with the connection") {
		withServer { tv ->
			tv.link()
			val page = page(tv, BaseItemKind.MOVIE, 501).show()
			settle()
			page.movie.rows.last().cards shouldHaveSize 4
			tv.client.signOut(tv.client.state.value.shouldBeInstanceOf<SeerrState.Linked>().profile)
			page.viewModel.retry()
			settle()
			page.movie.rows.last().cards.shouldBeEmpty()
		}
	}

	test("the row stays when the server is away, and follows what was requested on another page") {
		withServer { tv ->
			tv.link()
			val page = page(tv, BaseItemKind.MOVIE, 501).show()
			settle()
			fun status() = page.movie.rows.last().cards.first { it.id == "movie/502" }.status
			status() shouldBe RequestStatus.NotInLibrary

			page.viewModel.onHide()
			tv.seerr.addRequest(AnnasAccount, "movie", 502)
			tv.server.onChange()
			settle()
			status() shouldBe RequestStatus.NotInLibrary
			page.viewModel.onShow()
			settle()
			status() shouldBe RequestStatus.Requested

			tv.seerr.failNext("movie/501/recommendations", Fault.NoConnection)
			repeat(2) {
				page.viewModel.retry()
				settle()
				status() shouldBe RequestStatus.Requested
			}
			tv.seerr.down = 502
			tv.client.connect()
			page.viewModel.retry()
			settle()
			status() shouldBe RequestStatus.Requested
		}
	}

	test("asks again after a while") {
		withServer { tv ->
			tv.seerr.down = 502
			val page = page(tv, BaseItemKind.MOVIE, 501).show()
			settle()
			val calls = tv.seerr.calls.size
			page.clock.advance(java.time.Duration.ofMinutes(5.minutes.inWholeMinutes))
			page.viewModel.retry()
			settle()
			(tv.seerr.calls.size > calls) shouldBe true
			page.events.shouldBeEmpty()
		}
	}

	test("a series offers its missing seasons") {
		withServer { tv ->
			tv.link()
			tv.seerr.addToLibrary("tv", 501, id(10).toString(), seasons = listOf(1, 2))
			val page = page(tv, BaseItemKind.SERIES, 501).show()
			settle()
			page.series.sheets.menu() shouldContain ItemAction.MoreSeasons
			page.viewModel.onAction(ItemAction.MoreSeasons)
			settle()
			page.events shouldContainExactly listOf(ItemEvent.OpenPage(Route.SeerrTitle(isMovie = false, 501, asks = true)))

			tv.seerr.addToLibrary("tv", 501, id(10).toString(), seasons = listOf(1, 2, 3))
			val complete = page(tv, BaseItemKind.SERIES, 501).show()
			settle()
			complete.series.sheets.menu() shouldNotContain ItemAction.MoreSeasons
		}
	}

	test("a series that Seerr has not noticed yet offers no seasons as missing") {
		withServer { tv ->
			tv.link()
			tv.seerr.approve(tv.seerr.addRequest(1, "tv", 501, listOf(3)))
			val page = page(tv, BaseItemKind.SERIES, 501).show()
			settle()
			page.series.sheets.menu() shouldNotContain ItemAction.MoreSeasons
		}
	}

	test("a person leads to what the library does not have") {
		withServer { tv ->
			tv.link()
			tv.seerr.addToLibrary("movie", 503, id(11).toString())
			val page = page(tv, BaseItemKind.PERSON, 9001)
			// Seerr has not heard of this one yet.
			page.library.onItems = { request ->
				val movie = movie(12).copy(providerIds = mapOf("Tmdb" to "501"))
				if (request.includeItemTypes == listOf(BaseItemKind.MOVIE)) listOf(movie) else emptyList()
			}
			page.show()
			settle()
			page.person.rows.last().cards.map { it.id } shouldContainExactly listOf("tv/501", "tv/603")
		}
	}
})
