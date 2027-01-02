package app.crackflix.tv.login

import app.crackflix.tv.TestClock
import app.crackflix.tv.offline
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.model.api.QuickConnectResult
import java.time.LocalDateTime
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class QuickConnectRequestsTests : FunSpec({
	/** A server that hands out 100001, 100002 and so on. */
	class Server(scope: TestScope) {
		var issued = 0
		var checks = 0
		val approved = mutableSetOf<String>()
		var initiateFailure: ApiClientException? = null
		var checkFailure: ApiClientException? = null
		val seen = mutableListOf<QuickConnectProgress>()

		private val requests = QuickConnectRequests(
			initiate = {
				initiateFailure?.let { throw it }
				issued++
				result("secret-$issued")
			},
			check = { secret ->
				checks++
				checkFailure?.let { throw it }
				result(secret)
			},
			clock = TestClock(),
			timeSource = scope.testScheduler.timeSource,
		)

		val job = requests.progress.onEach(seen::add).launchIn(scope.backgroundScope)
		val codes get() = seen.map { (it as? QuickConnectProgress.Pending)?.code ?: it.toString() }

		private fun result(secret: String) = QuickConnectResult(
			authenticated = secret in approved,
			secret = secret,
			code = "10000" + secret.substringAfter('-'),
			deviceId = "",
			deviceName = "",
			appName = "",
			appVersion = "",
			dateAdded = LocalDateTime.MIN,
		)
	}

	test("nobody is signed in before the code was approved") {
		runTest {
			val server = Server(this)
			advanceTimeBy(3.minutes)
			server.codes shouldContainExactly listOf("100001")

			server.approved += "secret-1"
			advanceTimeBy(6.seconds)
			server.seen.last().shouldBeInstanceOf<QuickConnectProgress.Approved>().secret shouldBe "secret-1"
			server.job.isCompleted shouldBe true
		}
	}

	test("only an expired code is replaced") {
		runTest {
			val server = Server(this)
			advanceTimeBy(QuickConnectRequests.Lifetime - 1.seconds)
			server.issued shouldBe 1
			advanceTimeBy(2.seconds)
			server.codes shouldContainExactly listOf("100001", "100002")

			server.approved += "secret-2"
			advanceTimeBy(6.seconds)
			server.seen.last().shouldBeInstanceOf<QuickConnectProgress.Approved>().secret shouldBe "secret-2"
		}
	}

	test("a code the server no longer knows is replaced at once") {
		runTest {
			val server = Server(this)
			runCurrent()
			server.checkFailure = InvalidStatusException(404)
			advanceTimeBy(6.seconds)
			server.checkFailure = null
			server.codes shouldContainExactly listOf("100001", "100002")
		}
	}

	test("the code survives a network that is away for a moment") {
		runTest {
			val server = Server(this)
			runCurrent()
			server.checkFailure = offline()
			advanceTimeBy(1.minutes)
			server.codes shouldContainExactly listOf("100001")

			server.checkFailure = null
			server.approved += "secret-1"
			advanceTimeBy(6.seconds)
			server.seen.last().shouldBeInstanceOf<QuickConnectProgress.Approved>()
		}
	}

	test("a server that cannot be reached is asked again until it answers") {
		runTest {
			val server = Server(this).apply { initiateFailure = offline() }
			advanceTimeBy(6.seconds)
			server.seen shouldContainExactly listOf(QuickConnectProgress.Unreachable, QuickConnectProgress.Unreachable)
			server.initiateFailure = null
			advanceTimeBy(5.seconds)
			server.codes.last() shouldBe "100001"
		}
	}

	test("it gives up when the server has Quick Connect turned off") {
		runTest {
			val server = Server(this).apply { initiateFailure = InvalidStatusException(401) }
			runCurrent()
			server.seen shouldContainExactly listOf(QuickConnectProgress.Unavailable)
			server.job.isCompleted shouldBe true
		}
		runTest {
			val server = Server(this)
			runCurrent()
			server.checkFailure = InvalidStatusException(401)
			advanceTimeBy(6.seconds)
			server.seen.last() shouldBe QuickConnectProgress.Unavailable
		}
	}

	test("nothing is sent after the user has left") {
		runTest {
			val server = Server(this)
			advanceTimeBy(11.seconds)
			server.job.cancel()
			val checks = server.checks
			advanceTimeBy(30.minutes)
			server.checks shouldBe checks
			server.issued shouldBe 1
		}
	}
})
