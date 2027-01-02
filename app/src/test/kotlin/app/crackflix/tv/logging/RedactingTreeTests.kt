package app.crackflix.tv.logging

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class RedactingTreeTests : FunSpec({
	test("codes, secrets and tokens are taken out of addresses") {
		redact("GET https://example.org/QuickConnect/Connect?secret=8d2f") shouldBe "GET https://example.org/QuickConnect/Connect?secret=***"
		redact("POST https://example.org/QuickConnect/Authorize?code=123456&userId=7") shouldBe
			"POST https://example.org/QuickConnect/Authorize?code=***&userId=7"
		redact("https://example.org/Videos/1/stream?static=true&ApiKey=abc and https://example.org/a?api_key=def") shouldBe
			"https://example.org/Videos/1/stream?static=true&ApiKey=*** and https://example.org/a?api_key=***"
	}

	test("the user name and password of an address are taken out") {
		redact("GET http://tvuser:hunter2@localhost:8096/QuickConnect/Connect?secret=8d2f") shouldBe
			"GET http://localhost:8096/QuickConnect/Connect?secret=***"
		redact("Adding server https://tvuser:hunt@r2@media.example.org") shouldBe "Adding server https://media.example.org"
		// As somebody types it
		redact("Adding server tvuser:hunter2@media.example.org:8096") shouldBe "Adding server media.example.org:8096"
	}

	test("every line of a stack trace is covered") {
		redact("Failed\n\nIOException: https://example.org/x?Token=abc\n\tat Some.code(File.kt:1)") shouldBe
			"Failed\n\nIOException: https://example.org/x?Token=***\n\tat Some.code(File.kt:1)"
	}

	test("everything else stays readable") {
		listOf(
			"GET https://example.org/Items?searchTerm=secret&limit=20",
			"The code=5 was not expected",
			"https://example.org/Items?postcode=1000",
			"https://example.org/Users?name=anna@example.org",
			"Cancelled: Coroutine{Active}@1f2e3d, see https://example.org/@help",
		).forEach { redact(it) shouldBe it }
	}
})
