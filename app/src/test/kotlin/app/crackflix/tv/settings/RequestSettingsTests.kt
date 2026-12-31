package app.crackflix.tv.settings

import app.crackflix.tv.TestStrings
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.ui.settings.FactsBlock
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class RequestSettingsTests : FunSpec({
	fun onTv(block: suspend TestScope.(RequestFixture) -> Unit) = runTest {
		RequestFixture(this).use { block(it) }
	}

	fun RequestSettings.content() = SettingsContent(TestStrings).also { with(it) { describe() } }
	fun SettingsContent.facts() =
		pane.groups.flatMap { it.blocks }.filterIsInstance<FactsBlock>().single().facts.associate { it.label to it.value }

	// The page never stops watching, so there is no end to wait for.
	fun TestScope.settle() = advanceTimeBy(1.seconds)

	/** Opens the section and lets it load. */
	fun TestScope.open(server: RequestServer) = RequestSettings(server).also { settings ->
		backgroundScope.launch { settings.load {} }
		settle()
	}

	test("a build without a server says what is missing and offers nothing") {
		runTest {
			val content = open(RequestServer(null, backgroundScope)).content()
			content.pane.notice.shouldNotBeNull()
			content.onAction.keys.shouldBeEmpty()
		}
	}

	test("a closed gate can only be checked again") {
		onTv { tv ->
			tv.seerr.gateCookie = "closed"
			val settings = open(tv.server)
			settings.content().facts() shouldBe mapOf("Status" to "This TV isn’t let in yet")
			settings.content().onAction.keys.single() shouldBe "check-requests"

			tv.seerr.gateCookie = null
			settings.content().onAction.getValue("check-requests")()
			settings.content().facts() shouldBe mapOf("Status" to "Not connected")
		}
	}

	test("shows the account with its own limits, also after somebody else signed in") {
		onTv { tv ->
			tv.setAccount(AnnasAccount, anna) { copy(movieLimit = 5) }
			tv.setAccount(BramsAccount, bram) { copy(movieLimit = 2) }
			tv.link()
			val settings = open(tv.server)
			settings.content().facts().run {
				get("Requests go out as") shouldBe anna.name
				get("Movies left to request") shouldBe "5 of 5 in 7 days"
				get("Seasons left to request") shouldBe "No limit"
			}

			tv.signIn(bram)
			settle()
			settings.content().facts() shouldBe mapOf("Status" to "Not connected")
			tv.link()
			settle()
			settings.content().facts().run {
				get("Requests go out as") shouldBe bram.name
				get("Movies left to request") shouldBe "2 of 2 in 7 days"
			}
		}
	}

	test("disconnecting ends the session of the profile the question was about") {
		onTv { tv ->
			tv.link()
			val settings = open(tv.server)
			val asked = settings.content()
			asked.onAction.keys shouldContainExactlyInAnyOrder setOf("check-requests", "disconnect-requests")
			tv.signIn(bram)
			settle()
			tv.link()
			asked.onAction.getValue("disconnect-requests")()
			tv.seerr.openSessions shouldContain BramsAccount
			tv.seerr.openSessions shouldNotContain AnnasAccount
			tv.client.state.value.shouldBeInstanceOf<SeerrState.Linked>()
		}
	}

	test("the demo says that nothing is requested") {
		onTv { tv ->
			tv.link()
			open(RequestServer(tv.client, backgroundScope, isDemo = true)).content().facts()["Demo"] shouldBe "Nothing is requested anywhere"
		}
	}
})
