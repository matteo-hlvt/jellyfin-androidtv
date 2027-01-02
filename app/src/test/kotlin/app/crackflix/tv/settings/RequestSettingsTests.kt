package app.crackflix.tv.settings

import app.crackflix.tv.TestStrings
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.settings.ActionRow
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
import kotlin.time.Duration.Companion.milliseconds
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
			settings.content().facts()["Answers in"] shouldBe "This TV isn’t let in yet"
			settings.content().onAction.keys.single() shouldBe "check-requests"

			tv.seerr.gateCookie = null
			settings.content().onAction.getValue("check-requests")()
			settings.content().facts()["Seerr"] shouldBe "3.4.0"
		}
	}

	test("both profiles see only the server connection, with no quota lookups") {
		onTv { tv ->
			tv.link()
			tv.answerTime.value = 12.milliseconds
			val settings = open(tv.server)
			val expected = mapOf(
				"Name" to "Seerr",
				"Address" to "https://seerr.example.com",
				"Seerr" to "3.4.0",
				"Answers in" to "12 ms",
			)
			settings.content().facts() shouldBe expected
			tv.signIn(bram)
			settle()
			settings.content().facts() shouldBe expected
			tv.link()
			settle()
			settings.content().facts() shouldBe expected
			tv.seerr.calls.none { "quota" in it.path } shouldBe true
		}
	}

	test("missing version is harmless and a manual check refreshes it") {
		onTv { tv ->
			tv.link()
			tv.seerr.failNext("status", Fault.NoConnection)
			val settings = open(tv.server)
			settings.content().facts().keys shouldNotContain "Seerr"
			tv.client.state.value.shouldBeInstanceOf<SeerrState.Linked>()
			settings.content().onAction.getValue("check-requests")()
			settings.content().facts()["Seerr"] shouldBe "3.4.0"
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
			val pane = open(RequestServer(tv.client, backgroundScope, isDemo = true)).content().pane
			val check = pane.groups.first().blocks.filterIsInstance<ActionRow>().single()
			check.detail shouldBe "Nothing is requested anywhere"
		}
	}
})
