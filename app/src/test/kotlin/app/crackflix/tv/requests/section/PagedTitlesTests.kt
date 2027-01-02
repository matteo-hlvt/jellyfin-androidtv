package app.crackflix.tv.requests.section

import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.UnreachableReason
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeUnique
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.time.Duration.Companion.milliseconds

internal fun title(id: Int, status: DisplayStatus = DisplayStatus.NOT_IN_LIBRARY) = SeerrTitle(
	key = TitleKey(MediaType.MOVIE, id), title = "Movie $id", year = null, date = null, posterPath = null, backdropPath = null,
	voteAverage = null, voteCount = null, overview = null, genreIds = emptyList(), originalLanguage = null,
	status = status, status4k = DisplayStatus.NOT_IN_LIBRARY, blocklisted = false,
)

@OptIn(ExperimentalCoroutinesApi::class)
class PagedTitlesTests : FunSpec({
	class Server(var ids: List<Int>, val total: Int = ids.size) {
		val asked = mutableListOf<Int>()
		var isOffline = false
		var delay = 10.milliseconds

		suspend fun page(number: Int): SeerrResult<Page<SeerrTitle>> {
			asked += number
			delay(delay)
			if (isOffline) return SeerrResult.Failure(SeerrFailure.Access(AccessProblem.Unreachable(UnreachableReason.TIMEOUT)))
			val items = ids.drop((number - 1) * PagedTitles.PageSize).take(PagedTitles.PageSize).map { title(it) }
			return SeerrResult.Success(Page(items, number, (total + PagedTitles.PageSize - 1) / PagedTitles.PageSize, total))
		}

		fun list(scope: CoroutineScope) = PagedTitles(scope, ::page)
	}

	fun PagedTitles.ids() = titles.value!!.map { it?.key?.tmdbId }

	test("has its full length at once and loads what is looked at") {
		runTest {
			val server = Server((1..205).toList())
			val list = server.list(this)
			list.refresh().shouldBeNull()
			list.titles.value!! shouldHaveSize 205
			server.asked shouldContainExactly listOf(1)

			list.show(0..23)
			advanceUntilIdle()
			server.asked shouldContainExactly listOf(1, 2)

			list.show(180..204)
			advanceUntilIdle()
			server.asked.drop(2).sorted() shouldContainExactly listOf(9, 10, 11)
			list.ids().takeLast(5) shouldContainExactly (201..205).toList()
			list.ids()[60].shouldBeNull()
		}
	}

	test("a title that TMDB repeats on the next page is there once, and leaves no gap") {
		runTest {
			// Number 20 moved to the second page while somebody was reading the first.
			val server = Server((1..20) + (20..39) + (40..59))
			val list = server.list(this)
			list.refresh()
			list.show(0..59)
			advanceUntilIdle()
			list.ids() shouldContainExactly (1..59).toList()
			list.ids().shouldBeUnique()
		}
	}

	test("a title keeps its place when an earlier page with it arrives later") {
		runTest {
			val server = Server((1..40) + listOf(100, 25) + (43..160))
			val list = server.list(this)
			list.refresh()
			list.show(80..100)
			advanceUntilIdle()
			val before = list.ids().indexOf(25)
			before shouldBe -1
			list.show(20..60)
			advanceUntilIdle()
			list.ids().count { it == 25 } shouldBe 1
			list.ids().count { it == 100 } shouldBe 1
		}
	}

	test("never asks for more pages than TMDB delivers") {
		runTest {
			val server = Server((1..20).toList(), total = 900_000)
			val list = server.list(this)
			list.refresh()
			list.titles.value!! shouldHaveSize LastPage * PagedTitles.PageSize
			list.show(9_990..9_999)
			advanceUntilIdle()
			server.asked.max() shouldBe LastPage
		}
	}

	test("a refresh replaces what is on screen and the rest once it is looked at") {
		runTest {
			val server = Server((1..100).toList())
			val list = server.list(this)
			list.refresh()
			list.show(0..99)
			advanceUntilIdle()
			list.show(0..9)
			// Number 30 became popular and is on the first page now.
			server.ids = listOf(30) + (1..100).filter { it != 30 }
			server.asked.clear()
			list.refresh().shouldBeNull()
			server.asked.sorted() shouldContainExactly listOf(1, 2)
			list.ids().take(3) shouldContainExactly listOf(30, 1, 2)
			list.ids().filterNotNull().shouldBeUnique()
			list.show(60..99)
			advanceUntilIdle()
			server.asked shouldContain 4
		}
	}

	test("a page that failed arrives without scrolling, and nobody asks for it forever") {
		runTest {
			val server = Server((1..200).toList())
			val list = server.list(this)
			list.refresh()
			server.isOffline = true
			list.show(60..70)
			advanceTimeBy(5.seconds)
			list.ids()[60].shouldBeNull()
			server.isOffline = false
			advanceTimeBy(10.seconds)
			list.ids()[60] shouldBe 61

			server.isOffline = true
			list.show(150..160)
			advanceTimeBy(1.hours)
			val calls = server.asked.size
			advanceTimeBy(1.hours)
			server.asked.size shouldBe calls
		}
	}

	test("a page that fails at once is not taken for one that is still loading") {
		runTest {
			val server = Server((1..200).toList())
			val list = server.list(CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
			list.refresh()
			server.delay = Duration.ZERO
			server.isOffline = true
			list.show(60..70)
			server.isOffline = false
			list.show(60..70)
			list.ids()[60] shouldBe 61
		}
	}

	test("keeps what it has when a refresh or a page fails, and tries that page again") {
		runTest {
			val server = Server((1..100).toList())
			val list = server.list(this)
			list.refresh()
			server.isOffline = true
			(list.refresh() is SeerrFailure.Access) shouldBe true
			list.ids().take(2) shouldContainExactly listOf(1, 2)

			list.show(60..70)
			advanceUntilIdle()
			list.isIncomplete shouldBe true
			server.isOffline = false
			list.show(60..70)
			advanceUntilIdle()
			list.ids()[60] shouldBe 61
			list.refresh()
			list.isIncomplete shouldBe false
		}
	}
})
