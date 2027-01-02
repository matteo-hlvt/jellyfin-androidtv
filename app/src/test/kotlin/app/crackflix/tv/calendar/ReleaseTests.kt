package app.crackflix.tv.calendar

import app.crackflix.tv.item
import app.crackflix.tv.ui.calendar.ReleaseStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.util.TimeZone

class ReleaseTests : FunSpec({
	val amsterdam = ZoneId.of("Europe/Amsterdam")
	val denver = ZoneId.of("America/Denver")
	val kiritimati = ZoneId.of("Pacific/Kiritimati")
	val zones = listOf(amsterdam, denver, kiritimati)
	val deviceZone = TimeZone.getDefault()
	afterTest { TimeZone.setDefault(deviceZone) }

	/** The SDK converts dates to the zone of the device, which is that of the television. */
	fun momentIn(zone: ZoneId, moment: String): ReleaseMoment? {
		TimeZone.setDefault(TimeZone.getTimeZone(zone))
		return item(1, BaseItemKind.EPISODE).copy(premiereDate = premiere(moment)).premiereIn(zone)
	}

	test("a date without a time is the same day everywhere") {
		zones.forEach { momentIn(it, "2026-05-23T00:00:00Z") shouldBe ReleaseMoment(LocalDate.of(2026, 5, 23)) }
	}

	test("a moment is on the day it has here") {
		momentIn(amsterdam, "2026-05-23T22:30:00Z") shouldBe ReleaseMoment(LocalDate.of(2026, 5, 24), LocalTime.of(0, 30))
		momentIn(denver, "2026-05-24T02:00:00Z") shouldBe ReleaseMoment(LocalDate.of(2026, 5, 23), LocalTime.of(20, 0))
		momentIn(kiritimati, "2026-05-23T11:00:00Z") shouldBe ReleaseMoment(LocalDate.of(2026, 5, 24), LocalTime.of(1, 0))
	}

	test("midnight here is a date without a time too") {
		momentIn(amsterdam, "2026-05-22T22:00:00Z") shouldBe ReleaseMoment(LocalDate.of(2026, 5, 23))
	}

	test("an item without a date, or with one that means none, is on no day") {
		item(1, BaseItemKind.MOVIE).copy(productionYear = 2026).premiereIn(amsterdam).shouldBeNull()
		item(1, BaseItemKind.MOVIE).copy(premiereDate = LocalDateTime.MIN).premiereIn(amsterdam).shouldBeNull()
		item(1, BaseItemKind.MOVIE).copy(premiereDate = LocalDateTime.of(1, 1, 1, 0, 0)).premiereIn(amsterdam).shouldBeNull()
	}

	test("the air time of a series counts on the days it is on") {
		val series = item(9, BaseItemKind.SERIES).copy(airTime = "9:00 PM", airDays = listOf(DayOfWeek.SATURDAY))
		series.airTimeOn(LocalDate.of(2026, 5, 23)) shouldBe LocalTime.of(21, 0)
		series.airTimeOn(LocalDate.of(2026, 5, 24)).shouldBeNull()
		series.copy(airDays = null).airTimeOn(LocalDate.of(2026, 5, 23)).shouldBeNull()
	}

	test("reads the ways metadata writes a time") {
		listOf("21:00", "9:00 PM", "9pm", "21.00", "9 p.m.").map(::parseAirTime).distinct() shouldContainExactly listOf(LocalTime.of(21, 0))
		parseAirTime("12:15 am") shouldBe LocalTime.of(0, 15)
		parseAirTime("12pm") shouldBe LocalTime.NOON
		listOf("", "21", "25:00", "13 pm", "evening").mapNotNull(::parseAirTime) shouldBe emptyList()
	}

	test("the state follows the file, the download and the clock") {
		val release = release("a", "2026-05-23")
		val evening = LocalDateTime.of(2026, 5, 23, 22, 0)
		release.statusAt(evening) shouldBe ReleaseStatus.Scheduled
		release.statusAt(evening.plusHours(2)) shouldBe ReleaseStatus.Missing
		release.copy(dueAt = LocalDateTime.of(2026, 5, 23, 21, 0)).statusAt(evening) shouldBe ReleaseStatus.Missing
		release.copy(download = ReleaseDownload(.5f)).statusAt(evening) shouldBe ReleaseStatus.Downloading
		release.copy(download = ReleaseDownload(1f)).statusAt(evening) shouldBe ReleaseStatus.Downloaded
		release.copy(download = ReleaseDownload(.5f), isHere = true).statusAt(evening) shouldBe ReleaseStatus.Available
	}

	test("what both sources know appears once: there or not from the library, the download from the request") {
		val key = ReleaseKey.episode(501, 3, 1)
		val listed = release("library", "2026-05-23", key)
		val requested = release("request", "2026-05-22", key).copy(download = ReleaseDownload(.4f), request = key.title)
		val merged = mergeReleases(listOf(listed), listOf(requested)).single()
		merged.id shouldBe "library"
		merged.date shouldBe LocalDate.of(2026, 5, 23)
		merged.download shouldBe ReleaseDownload(.4f)
		merged.request shouldBe key.title
	}

	test("a double episode stands for both of its numbers") {
		val double = release("double", "2026-05-23", ReleaseKey.episode(501, 1, 1), ReleaseKey.episode(501, 1, 2))
		val requested = (1..3).map { release("request $it", "2026-05-23", ReleaseKey.episode(501, 1, it)) }
		mergeReleases(listOf(double), requested).map { it.id } shouldContainExactly listOf("double", "request 3")
	}

	test("a movie and a series with the same number are two titles") {
		val movie = release("movie", "2026-05-23", ReleaseKey.movie(501))
		mergeReleases(listOf(movie), listOf(release("episode", "2026-05-23", ReleaseKey.episode(501, 1, 1)))).size shouldBe 2
	}

	test("of two copies in the library the one with a file stays") {
		val key = ReleaseKey.movie(5)
		val copies = listOf(release("listed", "2026-05-23", key), release("file", "2026-05-23", key).copy(isHere = true))
		mergeReleases(copies, emptyList()).map { it.id } shouldContainExactly listOf("file")
	}

	test("a day starts with what has a time") {
		val day = listOf(release("later", "2026-05-23"), release("late", "2026-05-23").copy(time = LocalTime.of(22, 0)))
			.plus(release("early", "2026-05-23").copy(time = LocalTime.of(8, 0)))
		mergeReleases(day, emptyList()).map { it.id } shouldContainExactly listOf("early", "late", "later")
	}

	test("today announces what comes next, and once all is over what was last") {
		val day = LocalDate.of(2026, 5, 23)
		val eight = release("eight", "2026-05-23").copy(time = LocalTime.of(20, 0))
		val ten = release("ten", "2026-05-23").copy(time = LocalTime.of(22, 0))
		val here = release("here", "2026-05-23").copy(isHere = true)
		val open = release("open", "2026-05-23")
		val tomorrow = release("tomorrow", "2026-05-24")
		listOf(here, eight, ten, tomorrow).announcedAt(day.atTime(19, 0))?.id shouldBe "eight"
		listOf(here, eight, ten).announcedAt(day.atTime(21, 0))?.id shouldBe "ten"
		listOf(here, eight, open).announcedAt(day.atTime(21, 0))?.id shouldBe "open"
		listOf(here, eight, ten).announcedAt(day.atTime(23, 0))?.id shouldBe "ten"
		listOf(here).announcedAt(day.atTime(23, 0))?.id shouldBe "here"
		listOf(tomorrow).announcedAt(day.atTime(23, 0)).shouldBeNull()
	}
})
