package app.crackflix.tv.requests.title

import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.seerr.detail.Cancellation
import app.crackflix.tv.ui.seerr.detail.RequestFailure
import app.crackflix.tv.ui.seerr.detail.RequestOptionKind
import app.crackflix.tv.ui.seerr.detail.RequestSubmission
import app.crackflix.tv.ui.seerr.detail.RequestTerms
import app.crackflix.tv.ui.seerr.detail.SeasonStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class TitleRequestTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun withPages(block: suspend TitlePages.() -> Unit) = runTest {
		RequestFixture(this).use {
			it.link()
			TitlePages(this, it).block()
		}
	}

	fun TitlePages.confirm(page: SeerrTitleViewModel, vararg seasons: String) = page.actions.onRequest(setOf(*seasons))

	test("a movie is requested once, by the account the menu names") {
		withPages {
			val page = open(SaltAndIron)
			val menu = ask(page)
			menu.profile shouldBe "Anna"
			menu.facts shouldContainExactly listOf("2024", "1h 51m", "Drama · Crime")
			menu.terms shouldBe RequestTerms.NeedsApproval
			menu.run { listOf(quality, rootFolder, server) } shouldBe listOf(null, null, null)

			confirm(page)
			page.state.submission shouldBe RequestSubmission.Sending
			confirm(page)
			wait()

			val write = tv.seerr.writes.single()
			write.accountId shouldBe AnnasAccount
			write.body shouldBe """{"mediaType":"movie","mediaId":501,"is4k":false}"""
			page.state.submission shouldBe RequestSubmission.Submitted
			page.state.status shouldBe RequestStatus.Requested
			page.state.request?.canCancel shouldBe true
			page.state.menu.shouldBeNull()
			messages shouldContainExactly listOf("Requested Salt & Iron")
		}
	}

	test("the new state is there before the server has been asked again") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.beforeAnswer = { call -> if (call.method == "POST") tv.seerr.failNext("movie/501", Fault.NoConnection) }
			confirm(page)
			wait()
			page.state.status shouldBe RequestStatus.Requested
			page.state.request?.isOwn shouldBe true
		}
	}

	test("an account that needs no approval sees that beforehand and afterwards") {
		withPages {
			tv.setAccount(AnnasAccount, anna) {
				copy(name = "anna_h", permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_AUTO_APPROVE)
			}
			tv.signIn(bram)
			tv.signIn(anna)
			val page = open(SaltAndIron)
			val menu = ask(page)
			menu.terms shouldBe RequestTerms.AutoApproved
			menu.profile shouldBe "Anna · anna_h on Seerr"
			confirm(page)
			wait()
			page.state.status shouldBe RequestStatus.Approved
			messages shouldContainExactly listOf("Approved: Salt & Iron")
		}
	}

	test("a series is requested by its seasons") {
		withPages {
			tv.setAccount(AnnasAccount, anna) { copy(seasonLimit = 4) }
			tv.seerr.addRequest(BramsAccount, "tv", 501, listOf(1))
			val page = open(Northwind)
			val menu = ask(page)
			menu.terms shouldBe RequestTerms.Quota("4 of 4 seasons left this week")
			val seasons = menu.seasons.shouldNotBeNull()
			seasons.seasons.map { it.label to it.status } shouldContainExactly listOf(
				"Season 1" to SeasonStatus.Requested,
				"Season 2" to SeasonStatus.NotRequested,
				"Season 3" to SeasonStatus.NotRequested,
				"Specials" to SeasonStatus.NotRequested,
			)
			seasons.preselected shouldContainExactly setOf("2", "3")
			seasons.limit shouldBe 4

			// The first season was taken by somebody else, whatever the page sends.
			confirm(page, "1", "3")
			wait()
			tv.seerr.writes.single().run {
				accountId shouldBe AnnasAccount
				body shouldBe """{"mediaType":"tv","mediaId":501,"is4k":false,"seasons":[3]}"""
			}
			page.state.request?.seasons shouldBe "3"
			ask(page).seasons?.preselected shouldBe setOf("2")
		}
	}

	test("a server that takes no partial requests gets all that is missing") {
		withPages {
			tv.seerr.partialRequests = false
			tv.signIn(bram)
			tv.signIn(anna)
			val page = open(Northwind)
			ask(page).seasons?.allowsPartial shouldBe false
			confirm(page, "3")
			wait()
			tv.seerr.writes.single().body.shouldNotBeNull() shouldContain "\"seasons\":[0,1,2,3]"
		}
	}

	test("a server that has come to take only whole series says so, and the next press asks for everything") {
		withPages {
			val page = open(Northwind)
			ask(page)
			tv.seerr.partialRequests = false
			confirm(page, "2")
			wait()
			tv.seerr.writes.shouldBeEmpty()
			page.state.submission shouldBe RequestSubmission.Failed(
				RequestFailure.Declined,
				"This server only takes requests for everything that’s missing. Try again to request it all.",
			)
			page.state.menu?.seasons?.allowsPartial shouldBe false
			confirm(page, "2")
			wait()
			tv.seerr.writes.single().body.shouldNotBeNull() shouldContain "\"seasons\":[0,1,2,3]"
			page.state.submission shouldBe RequestSubmission.Submitted
		}
	}

	test("nothing is requested for whoever signs in while the menu is open") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.signIn(bram)
			// The page of Anna is still on screen at this moment.
			confirm(page)
			wait(10.seconds)
			tv.seerr.writes.shouldBeEmpty()
			messages shouldContainExactly listOf("! The profile or its Seerr account changed, so nothing was requested.")

			tv.link()
			val next = open(SaltAndIron)
			next.state.submission shouldBe RequestSubmission.Idle
			ask(next).profile shouldBe "Bram"
			// Whatever the page of Anna still does, it is not hers any more.
			confirm(page)
			wait(10.seconds)
			tv.seerr.writes.shouldBeEmpty()
		}
	}

	test("another account of the same person is asked about first") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			// Somebody replaced the account on the server. The session ended with it, and the profile connects to the new one.
			tv.setAccount(AnnasAccount, bram)
			tv.setAccount(BramsAccount, anna) { copy(name = "anna_new") }
			tv.seerr.expireSessions()
			page.actions.onRefresh()
			wait()
			tv.link()
			confirm(page)
			wait(10.seconds)
			tv.seerr.writes.shouldBeEmpty()

			ask(page).profile shouldBe "Anna · anna_new on Seerr"
			confirm(page)
			wait()
			tv.seerr.writes.single().accountId shouldBe BramsAccount
		}
	}

	test("a switch before the request goes out stops it") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.beforeAnswer = { call -> if (call.path.endsWith("quota")) tv.signIn(bram) }
			confirm(page)
			wait(10.seconds)
			tv.seerr.writes.shouldBeEmpty()
			messages.shouldBeEmpty()
		}
	}

	test("whoever confirmed a request that a sign-out stopped hears of it once they are back, and nobody else does") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.beforeAnswer = { call -> if (call.path.endsWith("quota")) tv.signOut() }
			confirm(page)
			wait(10.seconds)
			tv.signIn(bram)
			wait()
			messages.shouldBeEmpty()

			repeat(2) {
				tv.signIn(anna)
				wait()
			}
			messages shouldContainExactly listOf("! Salt & Iron wasn’t requested: you were signed out before it was sent.")
			tv.seerr.writes.shouldBeEmpty()
		}
	}

	test("a request on its way during a switch leaves no trace on the page of the next profile") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.beforeAnswer = { call -> if (call.method == "POST") tv.signIn(bram) }
			confirm(page)
			wait(10.seconds)
			tv.seerr.beforeAnswer = {}
			tv.seerr.writes.single().accountId shouldBe AnnasAccount
			messages.shouldBeEmpty()

			tv.link()
			val next = open(SaltAndIron)
			next.state.submission shouldBe RequestSubmission.Idle
			next.state.request.shouldNotBeNull().isOwn shouldBe false
			tv.seerr.writes shouldHaveSize 1
		}
	}

	test("a check that goes on for the last profile does not get in the way of the next one") {
		withPages {
			tv.signIn(bram)
			tv.link()
			tv.signIn(anna)
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.failNext("request", Fault.LostCall)
			confirm(page)
			wait()
			page.state.submission shouldBe RequestSubmission.Checking

			tv.signIn(bram)
			val next = open(SaltAndIron)
			ask(next)
			tv.seerr.failNext("request", Fault.LostCall)
			confirm(next)
			// By now the first look of Anna’s request would be due.
			wait(4.seconds)
			next.state.submission shouldBe RequestSubmission.Checking
			confirm(next)
			wait(10.seconds)
			next.state.submission shouldBe RequestSubmission.NotArrived
			confirm(next)
			wait()
			tv.seerr.writes.single().accountId shouldBe BramsAccount
			messages shouldContainExactly listOf("Requested Salt & Iron")
		}
	}

	test("an expired session and a closed gate send nothing and lead to the section") {
		for (end in listOf<RequestFixture.() -> Unit>({ seerr.expireSessions() }, { seerr.gateCookie = "closed" })) {
			withPages {
				val page = open(SaltAndIron)
				ask(page)
				tv.end()
				confirm(page)
				wait(5.seconds)
				tv.seerr.writes.shouldBeEmpty()
				messages.single() shouldContain "Nothing was requested"
				events shouldContainExactly listOf(SeerrTitleEvent.Open(Route.Seerr()))
			}
		}
	}

	test("without a connection nothing is sent, and it can be tried again") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.failNext("user", Fault.NoConnection)
			confirm(page)
			wait()
			page.state.submission shouldBe RequestSubmission.Failed(RequestFailure.Offline)
			messages.shouldBeEmpty()
			confirm(page)
			wait()
			page.state.submission shouldBe RequestSubmission.Submitted
			tv.seerr.writes shouldHaveSize 1
		}
	}

	test("a quota that was used up elsewhere is explained in the menu") {
		withPages {
			tv.setAccount(AnnasAccount, anna) { copy(movieLimit = 1) }
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.addRequest(AnnasAccount, "movie", 503)
			confirm(page)
			wait()
			page.state.submission shouldBe
				RequestSubmission.Failed(RequestFailure.QuotaReached, "You’ve used your 1 movie requests for 7 days.")
			page.state.menu.shouldNotBeNull()
			tv.seerr.writes.shouldBeEmpty()
		}
	}

	test("a title that somebody else has requested in the meantime") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.addRequest(BramsAccount, "movie", 501)
			confirm(page)
			wait()
			page.state.submission shouldBe RequestSubmission.Failed(RequestFailure.AlreadyRequested)
			page.state.status shouldBe RequestStatus.Requested
			// The menu stays to say so, until it is closed.
			page.state.menu.shouldNotBeNull()
			close(page)
			page.state.menu.shouldBeNull()
		}
	}

	test("a lost answer is looked up instead of asking again") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.failNext("request", Fault.LostAnswer)
			confirm(page)
			wait()
			page.state.submission shouldBe RequestSubmission.Checking
			wait(5.seconds)
			page.state.submission shouldBe RequestSubmission.Submitted
			page.state.request?.isOwn shouldBe true
			tv.seerr.writes shouldHaveSize 1
			messages shouldContainExactly listOf("Requested Salt & Iron")
		}
	}

	test("a request that never arrived needs another press") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.failNext("request", Fault.LostCall)
			confirm(page)
			wait(6.seconds)
			// One look is not enough.
			page.state.submission shouldBe RequestSubmission.Checking
			wait(4.seconds)
			page.state.submission shouldBe RequestSubmission.NotArrived
			tv.seerr.writes.shouldBeEmpty()
			wait(30.seconds)
			tv.seerr.writes.shouldBeEmpty()
			confirm(page)
			wait()
			page.state.submission shouldBe RequestSubmission.Submitted
			tv.seerr.writes shouldHaveSize 1
		}
	}

	test("a check that fails only offers another check") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.failNext("request", Fault.LostAnswer)
			tv.seerr.failNext("movie/501", Fault.NoConnection)
			confirm(page)
			wait(6.seconds)
			page.state.submission shouldBe RequestSubmission.Unverified
			confirm(page)
			wait()
			tv.seerr.writes shouldHaveSize 1

			// It is still open when the menu is opened again.
			close(page)
			page.actions.onDialog(true)
			page.actions.onMenu()
			page.state.submission shouldBe RequestSubmission.Unverified
			page.actions.onCheckRequest()
			page.state.submission shouldBe RequestSubmission.Checking
			wait()
			page.state.submission shouldBe RequestSubmission.Submitted
			tv.seerr.writes shouldHaveSize 1
		}
	}

	test("a request recorded under another account is a fault, not a success") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.recordRequestsAs = BramsAccount
			confirm(page)
			wait()
			messages shouldContainExactly listOf("! Seerr recorded this under another account. Tell whoever runs the server.")
			events shouldContainExactly listOf(SeerrTitleEvent.Open(Route.Seerr()))
		}
	}

	test("a request goes on when its page is closed, and its outcome becomes a message") {
		withPages {
			val page = open(SaltAndIron)
			ask(page)
			tv.seerr.failNext("request", Fault.LostAnswer)
			confirm(page)
			wait()
			close(page)
			page.onHide()

			val again = open(SaltAndIron)
			again.state.submission shouldBe RequestSubmission.Checking
			again.onHide()
			wait(5.seconds)
			messages shouldContainExactly listOf("Requested Salt & Iron")

			val other = open(Route.SeerrTitle(isMovie = true, 502))
			ask(other)
			tv.seerr.failNext("user", Fault.NoConnection)
			confirm(other)
			close(other)
			other.onHide()
			wait()
			messages.last() shouldBe "! Nightjar wasn’t requested: Seerr can’t be reached."
		}
	}

	test("the card of an older request leads to that one, and that one is taken back") {
		withPages {
			val first = tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(1))
			tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(3))
			open(Northwind).state.request?.seasons shouldBe "3"

			val page = open(Northwind.copy(request = first))
			page.state.request?.run { seasons to canCancel } shouldBe ("1" to true)
			page.actions.onCancelRequest()
			wait()
			tv.seerr.writes.last().path shouldBe "request/$first"
			page.state.request?.run { seasons to canCancel } shouldBe ("3" to true)
		}
	}

	test("the card of a declined request says so, and a new request takes its place") {
		withPages {
			val declined = tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(1)).also(tv.seerr::decline)
			tv.seerr.approve(tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(3)))
			val page = open(Northwind.copy(request = declined))
			page.state.request?.status shouldBe RequestStatus.Declined
			ask(page)
			page.actions.onRequest(setOf("1"))
			wait()
			page.state.request?.run { seasons to status } shouldBe ("1" to RequestStatus.Requested)
		}
	}

	test("a waiting request can be taken back") {
		withPages {
			tv.seerr.addRequest(AnnasAccount, "tv", 501, listOf(1))
			val page = open(Northwind)
			page.actions.onDialog(true)
			page.actions.onCancelRequest()
			page.state.request?.cancellation shouldBe Cancellation.Sending
			page.actions.onCancelRequest()
			wait()
			tv.seerr.writes.single().run { method to accountId } shouldBe ("DELETE" to AnnasAccount)
			page.state.request.shouldBeNull()
			page.state.status shouldBe RequestStatus.NotInLibrary
			messages shouldContainExactly listOf("Request for Northwind County cancelled")
		}
	}

	test("a request that was approved a moment ago stays, and so does one whose cancelling got lost") {
		withPages {
			val id = tv.seerr.addRequest(AnnasAccount, "movie", 501)
			val page = open(SaltAndIron)
			page.actions.onDialog(true)
			tv.seerr.approve(id)
			page.actions.onCancelRequest()
			wait()
			page.state.request.shouldNotBeNull().run {
				canCancel shouldBe false
				cancellation shouldBe Cancellation.Failed("It’s too late to cancel. The request has been answered in the meantime.")
			}
			page.state.status shouldBe RequestStatus.Approved
			tv.seerr.writes.shouldBeEmpty()

			tv.seerr.addRequest(AnnasAccount, "movie", 502)
			val other = open(Route.SeerrTitle(isMovie = true, 502))
			// The lookup before the deletion starts with the same path.
			tv.seerr.beforeAnswer = { call ->
				if (call.method == "GET" && call.path.startsWith("request/")) tv.seerr.failNext("request/", Fault.LostCall)
			}
			other.actions.onCancelRequest()
			wait()
			other.state.request.shouldNotBeNull().cancellation shouldBe Cancellation.Failed()
			tv.seerr.beforeAnswer = {}
			other.actions.onCancelRequest()
			wait()
			other.state.request.shouldBeNull()
		}
	}

	test("cancelling that ends after a switch is not the business of the next profile") {
		withPages {
			tv.signIn(bram)
			tv.link()
			tv.signIn(anna)
			tv.seerr.addRequest(AnnasAccount, "movie", 501)
			val page = open(SaltAndIron)
			tv.seerr.beforeAnswer = { call ->
				if (call.method == "DELETE") {
					tv.seerr.beforeAnswer = {}
					tv.signIn(bram)
				}
			}
			page.actions.onCancelRequest()
			wait(10.seconds)
			messages.shouldBeEmpty()
			events.shouldBeEmpty()
			page.state.run { request to status } shouldBe (null to RequestStatus.NotInLibrary)
		}
	}

	test("a declined request may be made again") {
		withPages {
			tv.seerr.decline(tv.seerr.addRequest(AnnasAccount, "movie", 501))
			val page = open(SaltAndIron)
			page.state.status shouldBe RequestStatus.Declined
			page.state.request.shouldNotBeNull()
			ask(page)
			confirm(page)
			wait()
			page.state.status shouldBe RequestStatus.Requested
		}
	}

	test("server, quality and folder are for those who may choose, and go out only if they were changed") {
		withPages {
			tv.setAccount(AnnasAccount, anna) { copy(permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_ADVANCED) }
			tv.signIn(bram)
			tv.signIn(anna)
			val page = open(SaltAndIron)
			val menu = ask(page)
			menu.quality?.value shouldBe "HD-1080p"
			menu.rootFolder?.run { value to detail } shouldBe ("/media/movies" to "2.4 TB free")
			menu.server?.value shouldBe "Movies"
			page.actions.onOption(RequestOptionKind.Quality, "6")
			page.state.menu?.quality?.value shouldBe "HD-720p"
			confirm(page)
			wait()
			tv.seerr.writes.single().body.shouldNotBeNull() shouldContain "\"serverId\":0,\"profileId\":6,\"rootFolder\":\"/media/movies\""

			val other = open(Route.SeerrTitle(isMovie = true, 502))
			tv.seerr.failNext("service", Fault.NoConnection)
			ask(other).run { listOf(quality, rootFolder, server) } shouldBe listOf(null, null, null)
			confirm(other)
			wait()
			tv.seerr.writes.last().body.shouldNotBeNull() shouldNotContain "serverId"
		}
	}
})
