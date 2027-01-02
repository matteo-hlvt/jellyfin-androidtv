package app.crackflix.tv.library

import app.crackflix.tv.TestStrings
import app.crackflix.tv.offline
import app.crackflix.tv.ui.model.NoticeKind
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidContentException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import java.io.IOException

class FailureTests : FunSpec({
	test("a server that does not answer is offline, no matter who says so") {
		// Coroutines wrap exceptions that cross from one to another.
		val wrapped = ApiClientException("", ApiClientException("", IOException()))
		listOf(offline(), IOException(), InvalidStatusException(502), InvalidStatusException(503), InvalidStatusException(504), wrapped).forEach {
			Failure.of(it) shouldBe Failure.Offline
		}
	}

	test("a refused token is not mistaken for a missing item or a broken server") {
		Failure.of(InvalidStatusException(401)) shouldBe Failure.SignedOut
		Failure.of(InvalidStatusException(404)) shouldBe Failure.NotFound
		Failure.of(InvalidStatusException(500)) shouldBe Failure.Server
		Failure.of(InvalidContentException("Unexpected token")) shouldBe Failure.Server
	}

	test("every failure offers a way out") {
		Failure.entries.forEach { TestStrings.notice(it).action.shouldNotBeNull() }
		TestStrings.notice(Failure.Offline).kind shouldBe NoticeKind.Offline
		TestStrings.notice(Failure.SignedOut).action shouldBe "Sign in"
	}
})
