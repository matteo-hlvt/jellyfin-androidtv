package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.RequestStatus.APPROVED
import app.crackflix.tv.seerr.RequestStatus.COMPLETED
import app.crackflix.tv.seerr.RequestStatus.DECLINED
import app.crackflix.tv.seerr.RequestStatus.FAILED
import app.crackflix.tv.seerr.RequestStatus.PENDING
import app.crackflix.tv.seerr.parse.LibraryStatus
import app.crackflix.tv.seerr.parse.displayStatus
import app.crackflix.tv.seerr.parse.parseTimeLeft
import app.crackflix.tv.seerr.parse.requestDisplayStatus
import app.crackflix.tv.seerr.parse.requestStatusOf
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes

private class Row(val library: LibraryStatus, val requests: List<RequestStatus>, val downloading: Boolean, val expected: DisplayStatus)

class DisplayStatusTest : FunSpec({
	test("the table of display statuses") {
		listOf(
			Row(LibraryStatus.ABSENT, emptyList(), false, DisplayStatus.NOT_IN_LIBRARY),
			Row(LibraryStatus.NOTHING, emptyList(), false, DisplayStatus.NOT_IN_LIBRARY),
			Row(LibraryStatus.DELETED, listOf(COMPLETED), false, DisplayStatus.NOT_IN_LIBRARY),
			Row(LibraryStatus.DELETED, listOf(COMPLETED, DECLINED), false, DisplayStatus.NOT_IN_LIBRARY),
			Row(LibraryStatus.UNREADABLE, listOf(PENDING), true, DisplayStatus.UNKNOWN),
			Row(LibraryStatus.BLOCKLISTED, emptyList(), false, DisplayStatus.UNKNOWN),
			Row(LibraryStatus.PENDING, emptyList(), false, DisplayStatus.REQUESTED),
			Row(LibraryStatus.PENDING, listOf(PENDING), false, DisplayStatus.REQUESTED),
			Row(LibraryStatus.PENDING, listOf(APPROVED), false, DisplayStatus.APPROVED),
			Row(LibraryStatus.PENDING, listOf(DECLINED), false, DisplayStatus.REQUESTED),
			Row(LibraryStatus.NOTHING, listOf(PENDING), false, DisplayStatus.REQUESTED),
			Row(LibraryStatus.NOTHING, listOf(APPROVED), false, DisplayStatus.APPROVED),
			Row(LibraryStatus.NOTHING, listOf(APPROVED), true, DisplayStatus.DOWNLOADING),
			Row(LibraryStatus.NOTHING, listOf(DECLINED), false, DisplayStatus.DECLINED),
			Row(LibraryStatus.NOTHING, listOf(DECLINED, PENDING), false, DisplayStatus.REQUESTED),
			Row(LibraryStatus.NOTHING, listOf(FAILED), false, DisplayStatus.FAILED),
			Row(LibraryStatus.NOTHING, listOf(RequestStatus.UNKNOWN), false, DisplayStatus.UNKNOWN),
			Row(LibraryStatus.PROCESSING, listOf(APPROVED), false, DisplayStatus.APPROVED),
			Row(LibraryStatus.PROCESSING, emptyList(), true, DisplayStatus.DOWNLOADING),
			Row(LibraryStatus.PROCESSING, listOf(FAILED), false, DisplayStatus.FAILED),
			Row(LibraryStatus.PARTIALLY_AVAILABLE, listOf(PENDING), true, DisplayStatus.PARTIALLY_AVAILABLE),
			Row(LibraryStatus.AVAILABLE, listOf(DECLINED), true, DisplayStatus.AVAILABLE),
		).forEach { row ->
			withClue("${row.library} ${row.requests} downloading=${row.downloading}") {
				displayStatus(row.library, row.requests, row.downloading) shouldBe row.expected
			}
		}
	}

	test("a request for some seasons has a status of its own") {
		fun status(request: RequestStatus, library: LibraryStatus, vararg seasons: RequestStatus, downloading: Boolean = false) =
			requestDisplayStatus(request, seasons.toList(), library, downloading)

		val partly = LibraryStatus.PARTIALLY_AVAILABLE
		status(APPROVED, partly, APPROVED, APPROVED) shouldBe DisplayStatus.APPROVED
		status(APPROVED, partly, COMPLETED, APPROVED) shouldBe DisplayStatus.PARTIALLY_AVAILABLE
		status(APPROVED, partly, COMPLETED, APPROVED, downloading = true) shouldBe DisplayStatus.DOWNLOADING
		status(APPROVED, partly, COMPLETED) shouldBe DisplayStatus.AVAILABLE
		status(APPROVED, partly) shouldBe DisplayStatus.PARTIALLY_AVAILABLE
		status(COMPLETED, partly, COMPLETED) shouldBe DisplayStatus.AVAILABLE
		status(PENDING, partly, PENDING) shouldBe DisplayStatus.REQUESTED
		// The files can be gone again.
		status(COMPLETED, LibraryStatus.DELETED, COMPLETED) shouldBe DisplayStatus.NOT_IN_LIBRARY
		status(APPROVED, LibraryStatus.PROCESSING, APPROVED) shouldBe DisplayStatus.APPROVED
		status(APPROVED, LibraryStatus.AVAILABLE, APPROVED) shouldBe DisplayStatus.AVAILABLE
	}

	test("numbers of the future are unreadable, not missing") {
		(1..7).map(LibraryStatus::of) shouldBe LibraryStatus.entries.filter { it != LibraryStatus.ABSENT && it != LibraryStatus.UNREADABLE }
		listOf(null, 0, 8, -1).forEach { LibraryStatus.of(it) shouldBe LibraryStatus.UNREADABLE }
		(1..5).map(::requestStatusOf) shouldBe listOf(PENDING, APPROVED, DECLINED, FAILED, COMPLETED)
		listOf(null, 0, 6).forEach { requestStatusOf(it) shouldBe RequestStatus.UNKNOWN }
	}

	test("remaining time of downloads") {
		parseTimeLeft("00:12:30") shouldBe 12.5.minutes
		parseTimeLeft("1.02:00:00") shouldBe 1.days + 2.hours
		parseTimeLeft("00:01:00.1234567") shouldBe 1.minutes
		listOf(null, "", "soon", "99999999999.00:00:00").forEach { parseTimeLeft(it).shouldBeNull() }
	}
})
