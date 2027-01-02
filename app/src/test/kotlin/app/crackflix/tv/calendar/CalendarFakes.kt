package app.crackflix.tv.calendar

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestStrings
import app.crackflix.tv.item
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.calendar.CalendarContent
import app.crackflix.tv.ui.calendar.CalendarFilter
import app.crackflix.tv.ui.calendar.CalendarItem
import app.crackflix.tv.ui.calendar.CalendarView
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.time.Duration

/** A date as the server sends it, "2026-05-23T20:00:00Z", after the SDK has converted it to the zone of the device. */
fun premiere(moment: String): LocalDateTime = Instant.parse(moment).atZone(ZoneId.systemDefault()).toLocalDateTime()

/** A date without a time. */
fun day(day: String): LocalDateTime = premiere("${day}T00:00:00Z")

fun BaseItemDto.on(day: String) = copy(premiereDate = day(day))
fun BaseItemDto.withoutFile() = copy(locationType = LocationType.VIRTUAL)
fun BaseItemDto.withTmdb(number: Int) = copy(providerIds = mapOf("Tmdb" to "$number"))

fun movie(number: Int, day: String, name: String = "Movie $number") = item(number, BaseItemKind.MOVIE, name).on(day)

/** Answers like the server: what premieres between two dates, the oldest first, with a file and without. */
internal class ReleaseLibrary : FakeLibrary() {
	val items = mutableListOf<BaseItemDto>()

	/** The ranges that were asked for, by their first day. */
	val ranges = mutableListOf<LocalDate>()

	init {
		onItems = ::find
		onItem = { id -> items.first { it.id == id }.copy(overview = "All about it") }
	}

	fun find(request: GetItemsRequest): List<BaseItemDto> {
		request.ids?.let { ids -> return items.filter { it.id in ids } }
		val start = request.minPremiereDate!!
		if (request.maxPremiereDate != null) {
			ranges += start.atZone(ZoneId.systemDefault()).withZoneSameInstant(ZoneOffset.UTC).toLocalDate().plusDays(1)
		}
		return items
			.filter { it.type in request.includeItemTypes!! }
			.filter { item -> item.premiereDate?.let { it >= start && it <= (request.maxPremiereDate ?: it) } == true }
			.sortedBy { it.premiereDate }
			.drop(request.startIndex ?: 0)
			.take(request.limit!!)
	}
}

internal class MemoryPreferences : CalendarPreferences {
	override var view = CalendarView.Week
	override var filter = CalendarFilter()
}

/** The time of [start], moving with the virtual time of the test. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class ScopeClock(private val scope: TestScope, private val start: Instant) : Clock() {
	override fun instant(): Instant = start.plusMillis(scope.currentTime)
	override fun getZone(): ZoneId = ZoneOffset.UTC
	override fun withZone(zone: ZoneId): Clock = this
}

/**
 * The calendar on a television in [zone], on a Saturday evening unless [start] says otherwise. Close it at the end of the test, because
 * the clock of the page would keep the test running.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CalendarFixture(
	private val scope: TestScope,
	server: RequestServer = RequestServer(null, scope.backgroundScope),
	start: String = "2026-05-23T19:50:00Z",
	zone: ZoneId = ZoneOffset.UTC,
) : AutoCloseable {
	val library = ReleaseLibrary()
	val preferences = MemoryPreferences()
	private val clock = ScopeClock(scope, Instant.parse(start))
	private val text = MediaText(TestStrings, clock)
	private val art = ItemArt(testApi())

	val viewModel = CalendarViewModel(
		library = LibraryReleases(library, MediaMapper(art, text, TestStrings, clock), art, text) { zone },
		requests = RequestReleases(server, QuietRequestAccess(server, scope.backgroundScope, clock), RequestMapper(text), text, clock),
		preferences = preferences,
		text = text,
		strings = TestStrings,
		loaders = PageLoaderFactory(library, DataRefreshService(), clock),
		clock = clock,
		zone = { zone },
	)

	val state get() = viewModel.state.value
	val items: List<CalendarItem> get() = (state.content as CalendarContent.Releases).items
	val titles get() = items.map { it.title }
	fun item(title: String) = items.single { it.title == title }

	/** Lets [time] pass. The page has a clock of its own, so waiting until nothing happens would take forever. */
	fun wait(time: Duration) {
		scope.advanceTimeBy(time)
		scope.runCurrent()
	}

	override fun close() = viewModel.onHide()

	fun series(number: Int, name: String = "Series $number", tmdb: Int? = null) = item(number, BaseItemKind.SERIES, name)
		.copy(providerIds = tmdb?.let { mapOf("Tmdb" to "$it") })
		.also { library.items += it }

	fun add(vararg items: BaseItemDto) {
		library.items += items
	}
}

internal fun release(id: String, day: String, vararg keys: ReleaseKey) =
	Release(id, ReleaseKind.Show, LocalDate.parse(day), "Title $id", keys = keys.toSet())
