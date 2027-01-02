package app.crackflix.tv.requests

import app.crackflix.tv.id
import app.crackflix.tv.seerr.SeerrState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class RequestServerTests : FunSpec({
	fun withServer(block: suspend TestScope.(RequestFixture) -> Unit) = runTest {
		RequestFixture(this).use { block(it) }
	}

	test("a build without a request server is never ready") {
		runTest { RequestServer(null, backgroundScope).isReady() shouldBe false }
	}

	test("finds out by itself whether the profile is connected") {
		withServer { tv ->
			tv.server.isReady() shouldBe false
			tv.link()

			tv.signIn(bram)
			tv.server.isReady() shouldBe false
			tv.signIn(anna)
			tv.client.state.value.shouldBeInstanceOf<SeerrState.NotChecked>()
			tv.server.isReady() shouldBe true
		}
	}

	test("asks only once while nothing changes") {
		withServer { tv ->
			tv.link()
			val calls = tv.seerr.calls.size
			tv.server.isReady() shouldBe true
			tv.seerr.calls shouldHaveSize calls
		}
	}

	test("is not ready behind a closed gate") {
		withServer { tv ->
			tv.seerr.gateCookie = "closed"
			tv.server.isReady() shouldBe false
			tv.client.state.value.shouldBeInstanceOf<SeerrState.Unavailable>()
		}
	}

	test("a forgotten profile has to connect again") {
		withServer { tv ->
			tv.link()
			tv.signOut()
			tv.server.forget(id(1), anna.id)
			runCurrent()
			tv.seerr.openSessions.shouldBeEmpty()

			tv.signIn(anna)
			tv.server.isReady() shouldBe false
		}
	}

	test("tells the pages about changes") {
		withServer { tv ->
			var changes = 0
			backgroundScope.launch { tv.server.changes.collect { changes++ } }
			runCurrent()
			tv.server.onChange()
			runCurrent()
			changes shouldBe 1
		}
	}
})
