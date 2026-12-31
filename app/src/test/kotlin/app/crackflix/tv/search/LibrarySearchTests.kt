package app.crackflix.tv.search

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.offline
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID

@OptIn(ExperimentalCoroutinesApi::class)
class LibrarySearchTests : FunSpec({
	class Library(vararg all: BaseItemDto) : FakeLibrary() {
		val all = all.toMutableList()
		var fails: (GetItemsRequest) -> Boolean = { false }

		override suspend fun item(id: UUID) = all.first { it.id == id }
			.let { it.copy(communityRating = 7.8f, overview = "Everything about ${it.name}") }

		override suspend fun items(request: GetItemsRequest): BaseItemDtoQueryResult {
			if (fails(request)) throw offline()
			val found = all.filter { it.type in request.includeItemTypes.orEmpty() }
				.filter { it.name.orEmpty().contains(request.searchTerm!!, ignoreCase = true) }
			val start = request.startIndex ?: 0
			return BaseItemDtoQueryResult(found.drop(start).take(request.limit!!), found.size, start)
		}
	}

	fun searchIn(library: FakeLibrary): LibrarySearch {
		val text = MediaText(TestStrings, TestClock())
		val art = ItemArt(testApi())
		return LibrarySearch(library, MediaMapper(art, text, TestStrings, TestClock()), art, text, TestStrings)
	}

	test("a title fits better the closer it is to what was typed") {
		matchRank("Saltkråkan", "saltkrakan") shouldBe 0
		matchRank("Salt & Iron", "salt iron") shouldBe 0
		matchRank("Salt & Iron", "sal") shouldBe 1
		matchRank("The Salt Road", "salt") shouldBe 2
		matchRank("Basalt", "salt") shouldBe 3
	}

	test("the best title stands above the rows with everything known about it, and is not repeated below") {
		runTest {
			val library = Library(
				item(1, BaseItemKind.MOVIE, "The Salt Road"),
				item(2, BaseItemKind.MOVIE, "Salt Flats", userData = userData(position = 30 * TicksPerMinute)).copy(runTimeTicks = 90 * TicksPerMinute),
				item(3, BaseItemKind.SERIES, "Assault on Saltmarsh"),
				episode(4, series = 9, season = 1, episode = 2, name = "Salt"),
				item(5, BaseItemKind.PERSON, "Sal Tomas"),
			)
			val search = searchIn(library).start("salt f", backgroundScope, null)
			runCurrent()
			search.answer.value.rows.shouldBeEmpty()
			val best = search.answer.value.best.shouldNotBeNull().result
			best.card.title shouldBe "Salt Flats"
			best.overview shouldBe "Everything about Salt Flats"
			best.chips.shouldContainExactly(MetaChip.Stars("7.8"), MetaChip.state("Resume"))
			best.facts.shouldContain("1h left")
			best.actions.map { it.id to it.style }.shouldContainExactly(
				SearchAction.Play to DetailAction.Style.Primary,
				SearchAction.Details to DetailAction.Style.Secondary,
				SearchAction.Favorite to DetailAction.Style.Icon,
			)
		}
	}

	test("the same words beat a title that only starts with them, whatever kind it is") {
		runTest {
			val library = Library(
				item(1, BaseItemKind.MOVIE, "Salt Flats"),
				item(3, BaseItemKind.SERIES, "The Salt Road"),
				episode(4, series = 9, season = 1, episode = 2, name = "Salt"),
			)
			val answer = searchIn(library).start("salt", backgroundScope, null).also { runCurrent() }.answer.value
			answer.best?.result?.card?.title shouldBe "Salt"
			answer.best?.result?.facts?.take(2).shouldNotBeNull().shouldContainExactly("Series 9", "S01 E02")
			answer.rows.single().run {
				title shouldBe "Matches"
				detail shouldBe "From library · 2 items"
				cards.map { it.title }.shouldContainExactly("Salt Flats", "The Salt Road")
			}
			(answer.targets.getValue(id(1).toString()) as SearchTarget.InLibrary).item.name shouldBe "Salt Flats"
		}
	}

	test("a person cannot be played") {
		runTest {
			val library = Library(item(5, BaseItemKind.PERSON, "Iris Halloran").copy(productionLocations = listOf("Bergen, Norway")))
			val best = searchIn(library).start("iris", backgroundScope, null).also { runCurrent() }.answer.value.best!!.result
			best.caption shouldBe "Person · From library"
			best.facts.shouldContainExactly("Bergen, Norway")
			best.chips.filterIsInstance<MetaChip.Label>().shouldBeEmpty()
			best.actions.map { it.id }.shouldContainExactly(SearchAction.Details, SearchAction.Favorite)
		}
	}

	test("a long row loads the rest when focus gets there, and keeps its length when it is brought up to date") {
		runTest {
			val library = Library(*(1..100).map { item(it, BaseItemKind.MOVIE, "Salt $it") }.toTypedArray())
			val source = searchIn(library)
			val search = source.start("salt", backgroundScope, null)
			runCurrent()
			search.answer.value.rows.single().run {
				cards.size shouldBe 39
				detail shouldBe "From library · 99 items"
			}
			search.onRowEnd("matches")
			search.onRowEnd("matches")
			runCurrent()
			search.answer.value.rows.single().cards.map { it.id }.run {
				size shouldBe 79
				distinct().size shouldBe 79
			}
			val refreshed = source.start("salt", backgroundScope, search).also { runCurrent() }
			refreshed.answer.value.rows.single().cards.size shouldBe 79
		}
	}

	test("a kind that cannot be loaded says so in its own row, and nothing at all is a failure") {
		runTest {
			val library = Library(item(1, BaseItemKind.MOVIE, "Salt Flats"), item(2, BaseItemKind.MOVIE, "Salt Road"))
			library.fails = { BaseItemKind.PERSON in it.includeItemTypes.orEmpty() }
			val answer = searchIn(library).start("salt", backgroundScope, null).also { runCurrent() }.answer.value
			answer.rows.map { it.id }.shouldContainExactly("matches", "people")
			answer.notices.keys.shouldContainExactly("people")
			answer.failure.shouldBeNull()

			library.fails = { true }
			searchIn(library).start("salt", backgroundScope, null).also { runCurrent() }.answer.value.failure shouldBe Failure.Offline
		}
	}
})
