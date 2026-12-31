package app.crackflix.tv.browse

import app.crackflix.tv.TestStrings
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.Failure
import app.crackflix.tv.offline
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.component.TileCard
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.Reflection
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseSourceTests : FunSpec({
	fun movies(count: Int) = (1..count).map { item(it, BaseItemKind.MOVIE, "Movie $it") }
	fun card(item: BaseItemDto) = MediaCard(item.id.toString(), item.name.orEmpty())
	fun BrowseListing.titles() = (content as BrowseContent.Items).library.items.mapNotNull { it?.title }
	fun BrowseListing.rows() = (content as BrowseContent.Rows).rows

	fun TestScope.titles(library: PagedLibrary, preferences: ListPreferences = MemoryListPreferences()) = TitleList(
		backgroundScope, library, TestStrings, preferences,
		TitleQuery(
			"movies", "All movies", GetItemsRequest(), ListOrder.Movies,
			filters = ListFilters(TestStrings, BaseItemKind.MOVIE),
			loadFilterOptions = { QueryFiltersLegacy(genres = listOf("Drama")) },
		),
		details = { Reflection(it.id.toString(), "Details of ${it.name}") },
		card = ::card,
	)

	context("a grid of titles") {
		test("it lists everything by name and says so") {
			runTest {
				val library = PagedLibrary(movies(20))
				val list = titles(library)
				list.listing.value.content shouldBe BrowseContent.Loading
				list.load().shouldBeNull()
				advanceTimeBy(1.seconds)
				list.listing.value.titles().size shouldBe 20
				list.listing.value.legend shouldBe "All movies · sorted by name (A–Z)"
				list.listing.value.filter!!.resultCount shouldBe 20
				list.listing.value.filter!!.groups.first().choices.single().label shouldBe "Drama"
				// Twenty titles need no letters.
				library.requests.size shouldBe 1
			}
		}

		test("letters belong to long lists that are sorted by name") {
			runTest {
				val library = PagedLibrary(movies(100))
				library.select = { request -> request.nameLessThan?.let { limit -> library.all.take(if (limit > "M") 100 else 0) } ?: library.all }
				val list = titles(library)
				list.load()
				advanceTimeBy(1.seconds)
				(list.listing.value.content as BrowseContent.Items).library.letterStarts shouldBe mapOf("M" to 0)

				list.onSort(list.listing.value.sort!!.by("rating")).shouldBeTrue()
				list.load()
				advanceTimeBy(1.seconds)
				(list.listing.value.content as BrowseContent.Items).library.letters.shouldBeEmpty()
				library.requests.last().sortBy!!.first() shouldBe ItemSortBy.COMMUNITY_RATING
			}
		}

		test("the order is remembered for the next time") {
			runTest {
				val preferences = MemoryListPreferences()
				val list = titles(PagedLibrary(movies(3)), preferences)
				list.onSort(list.listing.value.sort!!.by("added"))
				list.listing.value.legend shouldBe "All movies · sorted by date added (newest first)"
				preferences.sortings shouldBe mapOf("movies" to "-added")
				titles(PagedLibrary(movies(3)), preferences).listing.value.sort!!.selected shouldBe "added"
			}
		}

		test("another filter abandons what was still loading") {
			runTest {
				val library = PagedLibrary(movies(30))
				library.select = { if (ItemFilter.IS_UNPLAYED in it.filters.orEmpty()) library.all.take(4) else library.all }
				val list = titles(library)
				val first = launch { list.load() }
				advanceTimeBy(5.milliseconds)
				list.onFilter(list.listing.value.filter!!.toggle(ListFilters.Unwatched)).shouldBeTrue()
				list.listing.value.content shouldBe BrowseContent.Loading
				advanceTimeBy(1.milliseconds)
				withClue("the first load ends at once") { first.isActive.shouldBeFalse() }

				list.load().shouldBeNull()
				advanceTimeBy(1.seconds)
				list.listing.value.titles().size shouldBe 4
				list.listing.value.filter!!.resultCount shouldBe 4
				list.listing.value.filter!!.activeCount shouldBe 1
			}
		}

		test("a failure shows only when there is nothing else") {
			runTest {
				val library = PagedLibrary(movies(3)).apply { isOffline = true }
				val list = titles(library)
				list.load() shouldBe Failure.Offline
				advanceTimeBy(1.seconds)
				list.listing.value.content shouldBe BrowseContent.Offline

				library.isOffline = false
				list.load().shouldBeNull()
				advanceTimeBy(1.seconds)
				library.isOffline = true
				list.load() shouldBe Failure.Offline
				advanceTimeBy(1.seconds)
				list.listing.value.titles().size shouldBe 3
			}
		}

		test("the focused title is completed with its details") {
			runTest {
				val list = titles(PagedLibrary(movies(3)))
				list.load()
				advanceTimeBy(10.milliseconds)
				list.onFocus(id(2).toString())
				advanceTimeBy(1.seconds)
				list.listing.value.details!!.title shouldBe "Details of Movie 2"
			}
		}
	}

	context("rows") {
		fun row(id: String, items: List<BaseItemDto>, wait: Long = 0, failure: () -> Exception? = { null }) =
			BrowseRow(id, "Row $id", detail = { "$it items" }, card = ::card) { start, limit ->
				delay(wait)
				failure()?.let { throw it }
				RowItems(items.drop(start).take(limit), items.size)
			}

		fun TestScope.rows(vararg rows: BrowseRow) = RowList(backgroundScope, TestStrings, rows.map { RowGroup.Known(it) }) { null }

		test("they appear from the top down and leave out what is empty") {
			runTest {
				val known = listOf(row("a", movies(3), wait = 50), row("b", emptyList()), row("d", movies(2), wait = 10)).map { RowGroup.Known(it) }
				val groups = known.take(2) + RowGroup.Unknown { listOf(row("c1", movies(1)), row("c2", movies(1))) } + known.last()
				val list = RowList(backgroundScope, TestStrings, groups) { null }
				list.listing.value.rows().map { it.isLoading } shouldContainExactly listOf(true, true, true)
				val load = launch { list.load() }
				advanceTimeBy(20.milliseconds)
				withClue("the first row is still loading, so nothing takes its place") {
					list.listing.value.rows().map { it.isLoading } shouldContainExactly listOf(true, true, true)
				}
				load.join()
				list.listing.value.rows().map { it.id } shouldContainExactly listOf("a", "c1", "c2", "d")
				list.listing.value.rows().first().detail shouldBe "3 items"
			}
		}

		test("a row grows at its end, once, until it is complete") {
			runTest {
				var loads = 0
				val items = movies(90)
				val row = BrowseRow("a", "A", card = ::card) { start, limit ->
					loads++
					delay(10)
					RowItems(items.drop(start).take(limit), 90)
				}
				val list = rows(row)
				list.load()
				loads shouldBe 1
				repeat(3) { list.onRowEnd(list.listing.value.rows().single()) }
				advanceTimeBy(20.milliseconds)
				loads shouldBe 2
				list.listing.value.rows().single().cards.size shouldBe 80
				list.onRowEnd(list.listing.value.rows().single())
				advanceTimeBy(20.milliseconds)
				list.listing.value.rows().single().cards.size shouldBe 90
				list.onRowEnd(list.listing.value.rows().single())
				advanceTimeBy(20.milliseconds)
				loads shouldBe 3
				list.itemOf(id(90).toString())!!.name shouldBe "Movie 90"

				withClue("a refresh keeps the cards the user scrolled to") {
					list.load()
					list.listing.value.rows().single().cards.size shouldBe 90
				}
			}
		}

		test("a row that fails stays as it was, and the page fails only as a whole") {
			runTest {
				var failure: Exception? = null
				val list = rows(row("a", movies(3)) { failure }, row("b", movies(2)))
				list.load().shouldBeNull()
				failure = offline()
				list.load() shouldBe Failure.Offline
				list.listing.value.rows().map { it.cards.size } shouldContainExactly listOf(3, 2)

				val dead = rows(row("a", movies(3)) { offline() }, row("b", movies(3)) { offline() })
				dead.load() shouldBe Failure.Offline
				dead.listing.value.content shouldBe BrowseContent.Offline
			}
		}
	}

	context("groups") {
		val genres = listOf("Action", "Comedy", "Drama").mapIndexed { index, name -> item(200 + index, BaseItemKind.GENRE, name) }

		test("tiles take artwork nobody else shows as they come on screen") {
			runTest {
				val asked = mutableListOf<String>()
				val list = GroupList(
					backgroundScope, TestStrings, MemoryListPreferences(), "genres",
					loadItems = { genres },
					tile = { TileCard(it.id.toString(), it.name.orEmpty()) },
					legend = { count, order -> "$count · $order" },
					sampleArt = { item, used ->
						asked += item.name!!
						delay(asked.size * 10L)
						listOf("1", "2", "3", "4").filterNot(used::contains).take(2).map { Art(url = it, seed = it) }
					},
				)
				list.load().shouldBeNull()
				list.listing.value.legend shouldBe "3 · name (A–Z)"
				fun art() = (list.listing.value.content as BrowseContent.Tiles).tiles.map { tile -> tile.art.mapNotNull { it.url } }
				list.onShow(0..1)
				list.onShow(0..1)
				advanceTimeBy(100.milliseconds)
				asked shouldContainExactly listOf("Action", "Comedy")
				art().first() shouldContainExactly listOf("1", "2")
				art().last().shouldBeEmpty()

				list.onShow(2..2)
				advanceTimeBy(100.milliseconds)
				art().last() shouldContainExactly listOf("3", "4")
				withClue("a refresh keeps the artwork") {
					list.load()
					art().first() shouldContainExactly listOf("1", "2")
				}
			}
		}

		test("the direction turns around without asking the server") {
			runTest {
				var loads = 0
				val list = CardList(
					backgroundScope, TestStrings, MemoryListPreferences(), "people",
					loadItems = { loads++; genres },
					legend = { "People · $it" },
					details = { null },
					card = ::card,
				)
				list.load()
				list.onSort(list.listing.value.sort!!.copy(isDescending = true)).shouldBeFalse()
				list.listing.value.titles() shouldContainExactly listOf("Drama", "Comedy", "Action")
				list.listing.value.legend shouldBe "People · name (Z–A)"
				loads shouldBe 1
			}
		}

		test("a group that fails says why") {
			runTest {
				val list = CardList(backgroundScope, TestStrings, MemoryListPreferences(), "people", { throw offline() }, { it }, { null }, ::card)
				list.load() shouldBe Failure.Offline
				list.listing.value.content.shouldBeInstanceOf<BrowseContent.Offline>()
			}
		}
	}
})
