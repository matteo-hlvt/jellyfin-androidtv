package app.crackflix.tv.text

import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.time.LocalDate
import java.util.Locale
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class MediaTextTests : FunSpec({
	val text = MediaText(TestStrings, TestClock())
	val language = Locale.getDefault()

	beforeTest { Locale.setDefault(Locale.UK) }
	afterTest { Locale.setDefault(language) }

	test("durations drop what is zero and never show less than a minute") {
		text.duration(2.hours + 8.minutes) shouldBe "2h 08m"
		text.duration(2.hours) shouldBe "2h"
		text.duration(48.minutes + 59.seconds) shouldBe "48m"
		text.duration(12.seconds) shouldBe "1m"
	}

	test("the time left also says when that is over") {
		text.timeLeft(18.minutes) shouldBe "18m left"
		text.endsAt(2.hours + 8.minutes) shouldBe "Ends at 21:58"
		MediaText(TestStrings, TestClock(), uses24Hours = { false }).endsAt(2.hours + 8.minutes).lowercase() shouldBe "ends at 9:58 pm"
	}

	test("a short date has a year only when it is not this one") {
		text.shortDate(LocalDate.of(2026, 7, 12)) shouldBe "12 Jul"
		text.shortDate(LocalDate.of(2024, 7, 12)) shouldBe "12 Jul 2024"
		text.shortDate(Instant.parse("2026-07-12T10:00:00Z")) shouldBe "12 Jul"
	}

	test("episodes are numbered with two digits") {
		text.episode(4, 9) shouldBe "S04 E09"
		text.episode(1, 1, 2) shouldBe "S01 E01–E02"
		text.episode(1, 2, 2) shouldBe "S01 E02"
		text.episode(12, 104) shouldBe "S12 E104"
		text.episode(null, 7) shouldBe "E07"
		text.episode(3, null) shouldBe null
	}

	test("counts follow the plural rules") {
		text.seasons(1) shouldBe "1 season"
		text.seasons(4) shouldBe "4 seasons"
		text.episodes(1) shouldBe "1 episode"
		text.items(0) shouldBe "0 items"
	}

	test("scores and dates follow the language") {
		text.score(8.25f) shouldBe "8.3"
		text.percent(93.6f) shouldBe "94%"
		text.date(LocalDate.of(2026, 5, 23)) shouldBe "23 May 2026"
		Locale.setDefault(Locale.GERMANY)
		text.score(8.25f) shouldBe "8,3"
	}

	test("dotted leaves out what is missing") {
		dotted("S04 E09", null, "", "18m left") shouldBe "S04 E09 · 18m left"
		dotted(null, " ") shouldBe null
	}
})
