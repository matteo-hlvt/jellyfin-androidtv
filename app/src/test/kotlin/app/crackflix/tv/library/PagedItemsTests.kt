package app.crackflix.tv.library

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.PagedItems.Companion.PageSize
import app.crackflix.tv.offline
import app.crackflix.tv.ui.model.MediaCard
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.time.Duration
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PagedItemsTests : FunSpec({
	class Library(var all: List<BaseItemDto>) : FakeLibrary() {
		val starts = mutableListOf<Int>()
		var isOffline = false
		var delay = 10.milliseconds

		override suspend fun items(request: GetItemsRequest): BaseItemDtoQueryResult {
			val start = request.startIndex!!
			starts += start
			delay(delay)
			if (isOffline) throw offline()
			return BaseItemDtoQueryResult(items = all.drop(start).take(request.limit!!), totalRecordCount = all.size, startIndex = start)
		}
	}

	fun movies(count: Int) = (1..count).map { item(it, BaseItemKind.MOVIE, "Movie $it") }

	fun TestScope.paged(library: Library, scope: CoroutineScope = backgroundScope) =
		PagedItems(scope, library, GetItemsRequest()) { MediaCard(it.id.toString(), it.name.orEmpty()) }

	fun PagedItems.titles() = state.value.cards!!.map { it?.title }
	fun PagedItems.loaded() = state.value.cards!!.count { it != null }

	test("the list has its full length after the first answer") {
		runTest {
			val library = Library(movies(300))
			val items = paged(library)
			items.state.value shouldBe ItemList()
			items.refresh().shouldBeNull()
			items.state.value.cards!!.size shouldBe 300
			items.loaded() shouldBe PageSize
			items.titles().take(2) shouldContainExactly listOf("Movie 1", "Movie 2")
		}
	}

	test("it loads what is on screen and a little around it, once") {
		runTest {
			val library = Library(movies(1000))
			val items = paged(library)
			items.refresh()
			library.starts.clear()

			items.show(0..23)
			advanceTimeBy(20.milliseconds)
			library.starts shouldContainExactly emptyList()

			// The jump to a letter far down
			items.show(600..623)
			items.show(608..631)
			advanceTimeBy(20.milliseconds)
			library.starts shouldContainExactly listOf(8 * PageSize, 9 * PageSize, 10 * PageSize)
			items.titles()[600] shouldBe "Movie 601"
			items.itemOf(items.state.value.cards!![600]!!.id)!!.id shouldBe id(601)

			items.show(976..999)
			advanceTimeBy(20.milliseconds)
			library.starts.last() shouldBe 15 * PageSize
			items.titles().last() shouldBe "Movie 1000"
		}
	}

	test("a part that failed is tried again when it is shown again") {
		runTest {
			val library = Library(movies(300))
			val items = paged(library)
			items.refresh()
			library.isOffline = true
			items.show(200..223)
			advanceTimeBy(20.milliseconds)
			items.titles()[200].shouldBeNull()
			items.state.value.failure.shouldBeNull()

			library.isOffline = false
			items.show(200..224)
			advanceTimeBy(20.milliseconds)
			items.titles()[200] shouldBe "Movie 201"
		}
	}

	test("a part that failed arrives without scrolling, and nobody asks for it forever") {
		runTest {
			val library = Library(movies(300))
			val items = paged(library)
			items.refresh()
			library.isOffline = true
			items.show(120..136)
			advanceTimeBy(5.seconds)
			items.titles()[130].shouldBeNull()
			library.isOffline = false
			advanceTimeBy(10.seconds)
			items.titles()[130] shouldBe "Movie 131"
			items.titles()[120] shouldBe "Movie 121"

			library.isOffline = true
			items.show(250..260)
			advanceTimeBy(1.hours)
			val requests = library.starts.size
			advanceTimeBy(1.hours)
			library.starts.size shouldBe requests
		}
	}

	test("a part that fails at once is not taken for one that is still loading") {
		runTest {
			val library = Library(movies(300))
			val items = paged(library, CoroutineScope(backgroundScope.coroutineContext + UnconfinedTestDispatcher(testScheduler)))
			items.refresh()
			library.delay = Duration.ZERO
			library.isOffline = true
			items.show(120..136)
			library.isOffline = false
			items.show(120..136)
			items.titles()[130] shouldBe "Movie 131"
		}
	}

	test("without an answer there is a failure, and nothing to show") {
		runTest {
			val library = Library(movies(10)).apply { isOffline = true }
			val items = paged(library)
			items.refresh() shouldBe Failure.Offline
			items.state.value shouldBe ItemList(failure = Failure.Offline)
			library.isOffline = false
			items.refresh().shouldBeNull()
			items.loaded() shouldBe 10
		}
	}

	test("a failed refresh leaves everything in place") {
		runTest {
			val library = Library(movies(10))
			val items = paged(library)
			items.refresh()
			val before = items.state.value
			library.isOffline = true
			items.refresh() shouldBe Failure.Offline
			items.state.value shouldBe before
		}
	}

	test("a refresh follows the screen, and an item that moved is never in the list twice") {
		runTest {
			val library = Library(movies(200))
			val items = paged(library)
			items.refresh()
			items.show(64..90)
			advanceTimeBy(20.milliseconds)
			items.loaded() shouldBe 2 * PageSize

			// Something new at the top moves everything one place down.
			library.all = listOf(item(500, BaseItemKind.MOVIE, "New")) + library.all
			items.show(100..127)
			runCurrent()
			items.refresh()
			val titles = items.titles()
			titles.size shouldBe 201
			titles[64] shouldBe "Movie 64"
			titles.filterNotNull().let { it.distinct().size shouldBe it.size }

			// The first page is loaded again as soon as it is shown.
			items.show(0..20)
			advanceTimeBy(20.milliseconds)
			items.titles().first() shouldBe "New"
			items.titles()[63] shouldBe "Movie 63"
			items.titles().filterNotNull().let { it.distinct().size shouldBe it.size }
		}
	}

	test("a list can shrink to nothing") {
		runTest {
			val library = Library(movies(100))
			val items = paged(library)
			items.refresh()
			items.show(70..99)
			advanceTimeBy(20.milliseconds)
			library.all = emptyList()
			items.refresh().shouldBeNull()
			items.state.value.cards shouldBe emptyList()
			library.all = movies(3)
			items.refresh()
			items.loaded() shouldBe 3
		}
	}

	test("letters know where they start and which of them are empty") {
		runTest {
			val names = listOf("12 angry men", "alien", "amadeus", "brazil", "zodiac", "élite")
			val library = object : FakeLibrary() {
				override suspend fun items(request: GetItemsRequest): BaseItemDtoQueryResult {
					request.limit shouldBe 0
					val less = request.nameLessThan!!.lowercase()
					return BaseItemDtoQueryResult(items = emptyList(), totalRecordCount = names.count { it < less }, startIndex = 0)
				}
			}
			val letters = library.letters(GetItemsRequest(), names.size)
			letters.starts shouldBe mapOf("#" to 0, "A" to 1, "B" to 3, "Z" to 4)
			letters.letters.size shouldBe 27
			letters.letters.filter { it.hasItems }.map { it.label } shouldContainExactly listOf("#", "A", "B", "Z")
		}
	}
})
