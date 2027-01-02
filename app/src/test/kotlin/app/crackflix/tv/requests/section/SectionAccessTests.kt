package app.crackflix.tv.requests.section

import app.crackflix.tv.TestStrings
import app.crackflix.tv.id
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.seerr.link.LinkStep
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.R

private const val Authenticate = "auth/jellyfin/quickconnect/authenticate"

@OptIn(ExperimentalCoroutinesApi::class)
class SectionAccessTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun onTv(block: suspend TestScope.(Section) -> Unit) = runTest {
		RequestFixture(this).use { block(Section(this, it)) }
	}

	fun SeerrViewModel.shown() = state.value.access
	fun SeerrAccess.name() = (this as SeerrAccess.Linking).profile.badge.name

	test("a build without a server says so and does nothing") {
		runTest {
			RequestFixture(this).use { tv ->
				val page = Section(this, tv, RequestServer(null, backgroundScope)).open()
				page.shown() shouldBe SeerrAccess.NotSetUp
				tv.seerr.calls.shouldBeEmpty()
			}
		}
	}

	test("finds out where the profile stands when the page opens, and shows nothing of the tabs until then") {
		onTv { section ->
			val page = section.open()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().run {
				name() shouldBe "Anna"
				hasEnded shouldBe false
				hasProfileChanged shouldBe false
			}
			page.state.value.connection.shouldBeNull()
			section.calls("discover/trending").shouldBeEmpty()
			section.seerr.openSessions.shouldBeEmpty()
		}
	}

	test("says what stands in the way") {
		onTv { section ->
			val seerr = section.seerr
			seerr.failNext("settings/public", Fault.NoConnection)
			val page = section.open()
			page.shown() shouldBe SeerrAccess.Away

			seerr.down = 502
			page.access.onCheckAgain()
			page.access.access.value shouldBe SeerrAccess.Checking
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Down
			seerr.down = null

			seerr.gateCookie = "closed"
			page.access.onCheckAgain()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Gated(hasExpired = false)
			seerr.gateCookie = null

			seerr.mediaServerType = 1
			page.access.onCheckAgain()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Unusable
			seerr.mediaServerType = 2

			seerr.failNext("settings/public", Fault.Answer(200, "[]"))
			page.access.onCheckAgain()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Unusable

			page.access.onCheckAgain()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>()
		}
	}

	test("profiles of another server are told so") {
		onTv { section ->
			section.tv.signIn(anna, server = id(7))
			section.open().shown() shouldBe SeerrAccess.WrongServer("Living room")
			section.seerr.calls.shouldBeEmpty()
		}
	}

	test("coming back checks an obstacle again without hiding it") {
		onTv { section ->
			section.seerr.gateCookie = "closed"
			val page = section.open()
			page.onHide()
			page.onShow()
			page.shown() shouldBe SeerrAccess.Gated(hasExpired = false)
			section.seerr.gateCookie = null
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>()
		}
	}

	test("connects after a yes, step by step, and shows the tabs once the user goes on") {
		onTv { section ->
			val page = section.open()
			val steps = mutableListOf<LinkStep>()
			backgroundScope.launch { page.state.collect { state -> (state.access as? SeerrAccess.InProgress)?.let { steps += it.step } } }
			page.access.onConnect()
			advanceUntilIdle()
			steps.distinct() shouldContainExactly LinkStep.entries
			page.shown().shouldBeInstanceOf<SeerrAccess.Linked>().name() shouldBe "Anna"
			section.seerr.openSessions shouldContainExactly listOf(AnnasAccount)

			page.access.onContinue()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Ready
			page.rows.first().cards.isEmpty() shouldBe false
			section.open().shown() shouldBe SeerrAccess.Ready
		}
	}

	test("a second press on connect does nothing") {
		onTv { section ->
			val page = section.open()
			page.access.onConnect()
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.Linked>()
			section.calls("auth/jellyfin/quickconnect/initiate") shouldHaveSize 1
		}
	}

	test("nothing is connected after cancel, at whatever step it comes") {
		for (path in listOf("auth/jellyfin/quickconnect/initiate", "auth/jellyfin/quickconnect/check", Authenticate, "auth/me")) {
			onTv { section ->
				val page = section.open()
				var isCancelled = false
				section.seerr.beforeAnswer = { call ->
					if (call.path == path && !isCancelled) {
						isCancelled = true
						page.access.cancel()
					}
				}
				page.access.onConnect()
				advanceUntilIdle()
				isCancelled shouldBe true
				page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().hasProfileChanged shouldBe false
				section.seerr.openSessions.shouldBeEmpty()

				page.access.onConnect()
				advanceUntilIdle()
				page.shown().shouldBeInstanceOf<SeerrAccess.Linked>()
			}
		}
	}

	test("a connection that was made while cancel was pressed is taken back") {
		onTv { section ->
			val page = section.open()
			page.access.onConnect()
			backgroundScope.launch(Dispatchers.Unconfined) {
				section.tv.client.state.first { it is SeerrState.Linked }
				page.access.cancel()
			}
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>()
			section.seerr.openSessions.shouldBeEmpty()
		}
	}

	test("leaving the page ends connecting") {
		onTv { section ->
			val page = section.open()
			section.seerr.beforeAnswer = { if (it.path == Authenticate) page.onHide() }
			page.access.onConnect()
			advanceUntilIdle()
			section.seerr.openSessions.shouldBeEmpty()
			section.tv.client.state.value.shouldBeInstanceOf<SeerrState.NotLinked>()
			page.onShow()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>()
		}
	}

	test("failures say what helps, and trying again takes another question") {
		onTv { section ->
			val seerr = section.seerr
			val page = section.open()
			suspend fun fail(reason: Int, vararg args: Any) {
				page.access.onConnect()
				advanceUntilIdle()
				page.shown().shouldBeInstanceOf<SeerrAccess.Failed>().reason shouldBe TestStrings.get(reason, *args)
			}

			seerr.failNext("auth/jellyfin/quickconnect/check", Fault.Answer(404, """{"message":"No"}"""))
			fail(R.string.crackflix_requests_timed_out)
			seerr.failNext(Authenticate, Fault.Answer(401, """{"message":"No"}"""))
			fail(R.string.crackflix_requests_not_approved)
			seerr.failNext(Authenticate, Fault.Answer(403, """{"message":"No"}"""))
			fail(R.string.crackflix_requests_no_account, "Anna")
			seerr.failNext("auth/jellyfin/quickconnect/initiate", Fault.NoConnection)
			fail(R.string.crackflix_requests_connection_lost)
			seerr.failNext("auth/jellyfin/quickconnect/initiate", Fault.Answer(500, """{"message":"No"}"""))
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.Failed>().reason.shouldBeNull()

			seerr.openSessions.shouldBeEmpty()
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.Linked>()
		}
	}

	test("an account of somebody else is refused and can be corrected") {
		onTv { section ->
			val page = section.open()
			section.seerr.signInAs = BramsAccount
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.Mismatch>().name() shouldBe "Anna"
			section.seerr.openSessions.shouldBeEmpty()

			section.seerr.signInAs = null
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.Linked>()
		}
	}

	test("the gate closes while connecting") {
		onTv { section ->
			val page = section.open()
			section.seerr.gateCookie = "closed"
			page.access.onConnect()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Gated(hasExpired = false)
		}
	}

	test("a yes to one profile never connects the next one") {
		onTv { section ->
			val page = section.open()
			// Nobody has told the page yet when the press arrives.
			section.tv.signIn(bram)
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().run {
				name() shouldBe "Bram"
				hasProfileChanged shouldBe true
			}
			section.seerr.openSessions.shouldBeEmpty()

			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.Linked>().name() shouldBe "Bram"
			section.seerr.openSessions shouldContainExactly listOf(BramsAccount)
		}
	}

	test("a switch of the profile while connecting asks the new one") {
		onTv { section ->
			val page = section.open()
			section.seerr.beforeCall = { if (it.path == "auth/me") section.tv.signIn(bram) }
			page.access.onConnect()
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().run {
				name() shouldBe "Bram"
				hasProfileChanged shouldBe true
			}
			section.seerr.openSessions.shouldBeEmpty()
		}
	}

	test("signing out in between is not a change of the profile") {
		onTv { section ->
			val page = section.open()
			section.tv.signOut()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Checking
			section.tv.signIn(anna)
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().hasProfileChanged shouldBe false
		}
	}

	test("the gate closes while somebody browses, and opens again") {
		onTv { section ->
			val page = section.openLinked()
			page.shown() shouldBe SeerrAccess.Ready
			section.seerr.gateCookie = "closed"
			page.onSelectTab(SeerrTab.Movies)
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Gated(hasExpired = true)
			page.state.value.connection.shouldBeNull()

			section.seerr.gateCookie = null
			page.access.onCheckAgain()
			advanceUntilIdle()
			page.shown() shouldBe SeerrAccess.Ready
			page.state.value.selectedTab shouldBe SeerrTab.Movies
			page.cards.isEmpty() shouldBe false
		}
	}

	test("the session ends while somebody browses, and the question says so") {
		onTv { section ->
			val page = section.openLinked()
			section.seerr.expireSessions()
			page.onSelectTab(SeerrTab.Movies)
			advanceUntilIdle()
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().run {
				hasEnded shouldBe true
				hasProfileChanged shouldBe false
			}

			page.access.onConnect()
			advanceUntilIdle()
			page.access.onContinue()
			advanceUntilIdle()
			page.state.value.listing.content.shouldBeInstanceOf<BrowseContent.Items>()
		}
	}

	test("another profile starts with nothing of the one before") {
		onTv { section ->
			section.seerr.addRequest(AnnasAccount, "movie", 502)
			val bramsRequest = section.seerr.addRequest(BramsAccount, "tv", 602, listOf(1))
			val page = section.openLinked(SeerrTab.Requests)
			page.titles shouldContainExactly listOf("Nightjar")

			section.tv.signIn(bram)
			runCurrent()
			page.state.value.listing.content shouldBe BrowseContent.Loading
			page.state.value.requestDetails.isEmpty() shouldBe true
			advanceUntilIdle()
			page.access.onConnect()
			advanceUntilIdle()
			page.access.onContinue()
			settle()
			page.titles shouldContainExactly listOf("The Quiet Exchange")
			page.cards.single()!!.id shouldBe "$bramsRequest"
		}
	}

	test("a late answer for the last profile is dropped") {
		onTv { section ->
			section.seerr.addRequest(AnnasAccount, "movie", 502)
			section.tv.link()
			section.seerr.beforeAnswer = { if (it.path == "request") section.tv.signIn(bram) }
			val page = section.open(SeerrTab.Requests)
			page.shown().shouldBeInstanceOf<SeerrAccess.NotLinked>().name() shouldBe "Bram"
			page.state.value.listing.content shouldBe BrowseContent.Loading
			section.seerr.beforeAnswer = {}
		}
	}
})
