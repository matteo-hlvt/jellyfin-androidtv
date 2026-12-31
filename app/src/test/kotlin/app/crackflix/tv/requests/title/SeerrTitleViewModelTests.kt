package app.crackflix.tv.requests.title

import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.item.movie
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.seerr.detail.RequestStep
import app.crackflix.tv.ui.seerr.detail.SeasonStatus
import app.crackflix.tv.ui.seerr.detail.SeerrMetadata
import app.crackflix.tv.ui.seerr.detail.SeerrTitleProblem
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.sdk.model.api.BaseItemKind
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Salt & Iron and Northwind County, which share the number 501. */
internal val SaltAndIron = Route.SeerrTitle(isMovie = true, 501)
internal val Northwind = Route.SeerrTitle(isMovie = false, 501)

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrTitleViewModelTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun withPages(link: Boolean = true, block: suspend TitlePages.() -> Unit) = runTest {
		RequestFixture(this).use {
			if (link) it.link()
			TitlePages(this, it).block()
		}
	}

	test("shows what is known about a movie") {
		withPages {
			val state = open(SaltAndIron).state
			state.breadcrumb shouldContainExactly listOf("Discover", "Movies", "Salt & Iron")
			state.info.facts shouldContainExactly listOf("2024", "PG-13", "1h 51m", "Drama · Crime")
			state.info.chips shouldContainExactly listOf(MetaChip.Stars("7.8"), MetaChip.Critics("85%"), MetaChip.Tmdb("78%"))
			state.metadata shouldBe SeerrMetadata("7.8", "85%", "Released", null, "English", null, "$12,000,000", "Gull Street Pictures")
			state.status shouldBe RequestStatus.NotInLibrary
			state.row(TitleRow.Cast).cards.map { it.title to it.meta } shouldContainExactly
				listOf("Ilse Varga" to "Marta", "Noor Halabi" to "Lena", "Edda Lindqvist" to "Director")
			state.row(TitleRow.Similar).cards.map { it.id } shouldContainExactly listOf("movie/502", "movie/503", "movie/504", "movie/505")
			state.menu.shouldNotBeNull()
			state.play.shouldBeNull()
			state.trailers shouldHaveSize 1
		}
	}

	test("leaves out what nobody knows, and a trailer nothing can play") {
		withPages {
			val state = open(Route.SeerrTitle(isMovie = false, 603), trailers = false).state
			state.metadata.stars.shouldBeNull()
			state.metadata.critics.shouldBeNull()
			state.metadata.network shouldBe "Channel Fern"
			state.trailers.shouldBeEmpty()
		}
	}

	test("a slow part does not hold up the page, and a missing one leaves no gap") {
		withPages {
			tv.seerr.failNext("movie/501/similar", Fault.NoConnection)
			val state = open(SaltAndIron).state
			state.row(TitleRow.Similar).run { cards.shouldBeEmpty(); isLoading shouldBe false }
			state.row(TitleRow.Recommendations).cards shouldHaveSize 4
		}
	}

	test("cards and trailers open what they stand for") {
		withPages {
			val page = open(SaltAndIron)
			val cast = page.state.row(TitleRow.Cast)
			val similar = page.state.row(TitleRow.Similar)
			page.actions.onCard(cast, cast.cards.first())
			page.actions.onCard(similar, similar.cards.first())
			page.actions.onTrailer(page.state.trailers.single().id)
			wait()
			events shouldContainExactly listOf(
				SeerrTitleEvent.Open(Route.SeerrPerson(9001)),
				SeerrTitleEvent.Open(Route.SeerrTitle(isMovie = true, 502)),
				SeerrTitleEvent.Trailer("fakeTrailer501"),
			)
		}
	}

	test("a title that cannot be loaded says why, and a failed refresh keeps the page") {
		withPages {
			tv.seerr.failNext("movie/501", Fault.NoConnection)
			val page = open(SaltAndIron)
			page.page.value.shouldBeInstanceOf<SeerrTitlePage.Problem>().problem shouldBe SeerrTitleProblem.Offline
			page.retry()
			wait()
			page.state.info.title shouldBe "Salt & Iron"

			tv.seerr.failNext("movie/501", Fault.NoConnection)
			page.actions.onRefresh()
			wait()
			page.state.info.title shouldBe "Salt & Iron"
			open(Route.SeerrTitle(isMovie = true, 999)).page.value.shouldBeInstanceOf<SeerrTitlePage.Problem>()
			events.shouldBeEmpty()
		}
	}

	test("a profile that is not connected is sent to the section, once and only from a visible page") {
		withPages(link = false) {
			val page = open(SaltAndIron)
			page.retry()
			wait()
			events shouldContainExactly listOf(SeerrTitleEvent.Open(Route.Seerr()))
			page.onHide()
			page.retry()
			wait()
			events shouldHaveSize 1
			tv.seerr.calls.none { it.path.startsWith("movie") } shouldBe true
		}
	}

	test("plays only a title with the same number and of the same type") {
		withPages {
			tv.seerr.addToLibrary("movie", 501, id(10).toString())
			library.onItem = { movie(10, position = 48 * TicksPerMinute).copy(providerIds = mapOf("Tmdb" to "77")) }
			open(SaltAndIron).state.play.shouldBeNull()
			library.onItem = { item(10, BaseItemKind.SERIES).copy(providerIds = mapOf("Tmdb" to "501")) }
			open(SaltAndIron).state.play.shouldBeNull()
			library.onItem = { movie(10, position = 48 * TicksPerMinute).copy(providerIds = mapOf("Tmdb" to "501")) }
			val page = open(SaltAndIron)
			page.state.play shouldBe "Resume · 1h 12m left"
			page.state.menu.shouldBeNull()
			page.actions.onPlay()
			wait()
			events shouldContainExactly listOf(SeerrTitleEvent.Play(id(10)))
		}
	}

	test("a movie that is in the library is not requested again, even if Seerr has not heard of it") {
		withPages {
			library.onItems = { listOf(movie(9).copy(providerIds = mapOf("Tmdb" to "502")), movie(10).copy(providerIds = mapOf("Tmdb" to "501"))) }
			val state = open(SaltAndIron).state
			state.play shouldBe "Play"
			state.status shouldBe RequestStatus.Available
			state.menu.shouldBeNull()
			// The series with the same number has nothing to do with it.
			open(Northwind).state.run {
				play.shouldBeNull()
				status shouldBe RequestStatus.NotInLibrary
			}
		}
	}

	test("a series that is there in part goes on where it was left, and the rest can be requested") {
		withPages {
			tv.seerr.addToLibrary("tv", 501, id(20).toString(), seasons = listOf(1, 2))
			library.onItem = { item(20, BaseItemKind.SERIES).copy(providerIds = mapOf("Tmdb" to "501")) }
			library.onNextUp = { listOf(episode(31, 20, 2, 3, userData = userData(10 * TicksPerMinute)).copy(runTimeTicks = 40 * TicksPerMinute)) }
			val page = open(Northwind)
			page.state.play shouldBe "Resume S2 E3 · 30m left"
			page.state.status shouldBe RequestStatus.PartiallyAvailable
			page.state.menu?.seasons.shouldNotBeNull().preselected shouldContainExactly setOf("3")
			page.actions.onPlay()
			wait()
			events shouldContainExactly listOf(SeerrTitleEvent.Play(id(31)))
		}
	}

	test("seasons that Seerr has not noticed in the library yet are not requested again") {
		withPages {
			library.onItems = { request ->
				when {
					BaseItemKind.SERIES in request.includeItemTypes.orEmpty() ->
						listOf(item(20, BaseItemKind.SERIES, "Northwind County").copy(providerIds = mapOf("Tmdb" to "501")))
					request.limit == null -> (1..8).map { episode(100 + it, 20, 1, it) } + episode(201, 20, 2, 1)
					else -> emptyList()
				}
			}
			library.onNextUp = { listOf(episode(31, 20, 1, 1)) }
			val page = open(Northwind)
			page.state.status shouldBe RequestStatus.PartiallyAvailable
			page.state.menu?.seasons.shouldNotBeNull().run {
				seasons.map { it.status }.take(3) shouldContainExactly
					listOf(SeasonStatus.InLibrary, SeasonStatus.Partial, SeasonStatus.NotRequested)
				preselected shouldContainExactly setOf("3")
			}
			ask(page)
			page.actions.onRequest(setOf("3"))
			wait()
			page.state.menu?.seasons?.seasons.orEmpty().filter { it.isRequestable }.map { it.label } shouldNotContain "Season 1"
		}
	}

	test("says why nothing can be requested") {
		withPages {
			tv.seerr.blocklist("movie", 502)
			open(Route.SeerrTitle(isMovie = true, 502)).state.run {
				menu.shouldBeNull()
				status shouldBe RequestStatus.NotInLibrary
				blockedReason shouldBe "The server’s blocklist has this title, so it can’t be requested."
			}

			tv.setAccount(AnnasAccount, anna) { copy(movieLimit = 1, quotaDays = 7) }
			tv.seerr.addRequest(AnnasAccount, "movie", 503)
			open(SaltAndIron).state.run {
				menu.shouldBeNull()
				blockedReason shouldBe "You’ve used your 1 movie requests for 7 days."
			}

			tv.setAccount(BramsAccount, bram) { copy(permissions = 0) }
			tv.signIn(bram)
			wait()
			tv.link()
			open(Northwind).state.run {
				menu.shouldBeNull()
				blockedReason shouldBe "This profile isn’t allowed to request TV shows."
			}
		}
	}

	test("a request of somebody else is shown without a name and cannot be cancelled") {
		withPages {
			tv.seerr.addRequest(BramsAccount, "tv", 501, listOf(1, 2))
			val state = open(Northwind).state
			state.status shouldBe RequestStatus.Requested
			val request = state.request.shouldNotBeNull()
			request.isOwn shouldBe false
			request.canCancel shouldBe false
			request.seasons shouldBe "1–2"
			state.menu?.seasons?.seasons?.filter { it.isRequestable }?.map { it.label } shouldBe listOf("Season 3", "Specials")
		}
	}

	test("a failed request says that nobody can ask again") {
		withPages {
			tv.seerr.fail(tv.seerr.addRequest(AnnasAccount, "movie", 501))
			val state = open(SaltAndIron).state
			state.menu.shouldBeNull()
			state.blockedReason shouldBe
				"The download failed. Ask whoever runs Seerr to look into it."
			state.request?.steps?.last()?.stage shouldBe RequestStep.Stage.Failed
		}
	}

	test("follows a download while the page is visible") {
		withPages {
			val request = tv.seerr.addRequest(AnnasAccount, "movie", 501)
			val page = open(SaltAndIron)
			page.state.request?.steps?.map { it.stage to it.progress } shouldBe listOf(
				RequestStep.Stage.Requested to RequestStep.Progress.Done,
				RequestStep.Stage.Approved to RequestStep.Progress.Current,
				RequestStep.Stage.Downloading to RequestStep.Progress.Upcoming,
				RequestStep.Stage.Available to RequestStep.Progress.Upcoming,
			)
			tv.seerr.download(request, 0.25)
			wait(1.minutes)
			page.state.status shouldBe RequestStatus.Downloading
			val step = page.state.request?.steps?.single { it.progress == RequestStep.Progress.Current }.shouldNotBeNull()
			step.fraction shouldBe .25f
			step.detail shouldBe "12m left · 8 GB"

			page.onHide()
			val calls = tv.seerr.calls.size
			wait(5.minutes)
			tv.seerr.calls shouldHaveSize calls

			library.onItems = { listOf(movie(10).copy(providerIds = mapOf("Tmdb" to "501"))) }
			tv.seerr.complete(request)
			page.onShow()
			wait(20.seconds)
			page.state.status shouldBe RequestStatus.Available
			page.state.play shouldBe "Play"
			val end = tv.seerr.calls.size
			wait(5.minutes)
			tv.seerr.calls shouldHaveSize end
		}
	}

	test("a season pack has the size of one download, not of one for every episode") {
		withPages {
			tv.seerr.download(tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(1)), .25, episodes = 10)
			val step = open(Northwind).state.request?.steps?.single { it.progress == RequestStep.Progress.Current }.shouldNotBeNull()
			step.detail shouldBe "12m left · 8 GB"
			step.fraction shouldBe .25f
		}
	}

	test("the page of a series and the list of requests say the same about a request") {
		withPages {
			tv.seerr.complete(tv.seerr.addRequest(BramsAccount, "tv", 602, listOf(1)))
			tv.seerr.approve(tv.seerr.addRequest(AnnasAccount, "tv", 602, listOf(2)))
			open(Route.SeerrTitle(isMovie = false, 602)).state.run {
				status shouldBe RequestStatus.PartiallyAvailable
				request?.status shouldBe RequestStatus.Approved
			}
		}
	}

	test("a download that ends in front of the television can be played") {
		withPages {
			val request = tv.seerr.addRequest(AnnasAccount, "movie", 501)
			tv.seerr.download(request, 0.98)
			val page = open(SaltAndIron)
			page.state.play.shouldBeNull()
			library.onItems = {
				delay(200)
				listOf(movie(10).copy(providerIds = mapOf("Tmdb" to "501")))
			}
			tv.seerr.complete(request)
			wait(20.seconds)
			page.state.status shouldBe RequestStatus.Available
			page.state.play shouldBe "Play"
		}
	}

	test("nothing of a profile stays on the page when another one signs in") {
		withPages {
			tv.seerr.addRequest(AnnasAccount, "movie", 501)
			val page = open(SaltAndIron)
			page.state.request?.isOwn shouldBe true
			tv.signIn(bram)
			wait()
			page.page.value.shouldBeInstanceOf<SeerrTitlePage.Loading>()
			events shouldContain SeerrTitleEvent.Open(Route.Seerr())

			tv.link()
			page.onHide()
			page.onShow()
			wait()
			page.state.request.shouldNotBeNull().run { isOwn shouldBe false; canCancel shouldBe false }
		}
	}

	test("a late answer for the last profile is dropped") {
		withPages {
			tv.seerr.beforeAnswer = { call -> if (call.path == "movie/501") tv.signIn(bram) }
			val page = open(SaltAndIron)
			page.page.value.shouldBeInstanceOf<SeerrTitlePage.Loading>()
			tv.seerr.calls.none { it.accountId == BramsAccount } shouldBe true
		}
	}
})
