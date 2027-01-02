package app.crackflix.tv.search

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.offline
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.search.SearchContent
import app.crackflix.tv.ui.search.TopResult
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.sdk.model.api.BaseItemKind
import java.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Answers when the test says so. */
private class FakeSource(private val row: String) : SearchSource {
	class Search(val query: String, private val row: String, val scope: CoroutineScope) : RunningSearch {
		override val answer = MutableStateFlow(SearchAnswer())
		val rowEnds = mutableListOf<String>()

		override fun onRowEnd(row: String) {
			rowEnds += row
		}

		fun find(vararg titles: String, isComplete: Boolean = true, rank: Int? = null) {
			answer.value = SearchAnswer(
				rows = if (titles.isEmpty()) emptyList() else listOf(MediaRow(row, row, cards = titles.map { MediaCard("$row-$it", it) })),
				best = rank?.let { BestMatch(it, TopResult(MediaCard("$row-best", "Best of $row"))) },
				targets = titles.associate { "$row-$it" to SearchTarget.InLibrary(item(1, BaseItemKind.MOVIE, it)) },
				isComplete = isComplete,
			)
		}

		fun fail(failure: Failure) {
			val notice = Notice(NoticeKind.Offline, "Failed")
			answer.value = SearchAnswer(listOf(MediaRow(row, row)), notices = mapOf(row to notice), failure = failure, isComplete = true)
		}
	}

	val searches = mutableListOf<Search>()

	override fun start(query: String, scope: CoroutineScope, previous: RunningSearch?) = Search(query, row, scope).also { searches += it }
}

private class MemoryRecentSearches(vararg first: String) : RecentSearches {
	override var all = first.toList()

	override fun remember(query: String) {
		all = listOf(query) + (all - query)
	}

	override fun clear() {
		all = emptyList()
	}
}

@OptIn(ExperimentalCoroutinesApi::class)
class SearchViewModelTests : FunSpec({
	class Page(query: String = "", sourceCount: Int = 1) {
		val sources = List(sourceCount) { FakeSource("row$it") }
		val source = sources.first()
		val library = FakeLibrary()
		val recent = MemoryRecentSearches("nightjar")
		val clock = TestClock()
		var suggestions: suspend () -> SearchAnswer = { SearchAnswer() }
		val viewModel = SearchViewModel(
			query,
			sources,
			{ suggestions() },
			recent,
			TestStrings,
			PageLoaderFactory(library, DataRefreshService(), clock),
		)
		val state get() = viewModel.state.value
		val results get() = state.content as SearchContent.Results
		val titles get() = results.rows.flatMap { row -> row.cards.map { it.title } }
	}

	fun pageTest(name: String, block: suspend TestScope.() -> Unit) = test(name) {
		val dispatcher = StandardTestDispatcher()
		Dispatchers.setMain(dispatcher)
		try {
			runTest(dispatcher) { block() }
		} finally {
			Dispatchers.resetMain()
		}
	}

	pageTest("typing quickly searches once, for the whole text") {
		val page = Page()
		listOf("s", "sa", "sal").forEach {
			page.viewModel.onQueryChange(it)
			advanceTimeBy(100.milliseconds)
		}
		page.state.isSearching.shouldBeTrue()
		page.source.searches.shouldBeEmpty()
		advanceTimeBy(400.milliseconds)
		page.source.searches.map { it.query }.shouldContainExactly("sal")

		page.source.searches.single().find("Salt Flats")
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats")
		page.state.isSearching.shouldBeFalse()
	}

	pageTest("what was found stays on the page until there is something new") {
		val page = Page()
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.source.searches.last().find("Salt Flats")
		runCurrent()

		page.viewModel.onQueryChange("salt r")
		advanceTimeBy(500.milliseconds)
		page.titles.shouldContainExactly("Salt Flats")
		page.state.isSearching.shouldBeTrue()

		page.source.searches.last().find("The Salt Road", isComplete = false)
		runCurrent()
		page.results.query shouldBe "salt r"
		page.titles.shouldContainExactly("The Salt Road")
		page.state.isSearching.shouldBeTrue()
	}

	pageTest("a late answer to an earlier text is ignored") {
		val page = Page()
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.viewModel.onQueryChange("salm")
		advanceTimeBy(500.milliseconds)
		page.source.searches.last().find("Salmon")
		runCurrent()
		page.source.searches.first().find("Salt Flats")
		runCurrent()
		page.titles.shouldContainExactly("Salmon")
	}

	pageTest("clearing the field stops the search and empties the page") {
		val page = Page()
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.source.searches.last().find("Salt Flats")
		runCurrent()
		page.viewModel.onQueryChange("salt")
		advanceTimeBy(500.milliseconds)
		page.viewModel.onQueryChange("")
		page.source.searches.last().find("The Salt Road")
		runCurrent()
		page.state.content shouldBe SearchContent.Idle
		page.state.isSearching.shouldBeFalse()
	}

	pageTest("a space at the end or a letter that is taken back does not search visibly again") {
		val page = Page()
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.source.searches.last().find("Salt Flats")
		runCurrent()

		page.viewModel.onQueryChange("sal ")
		page.state.isSearching.shouldBeFalse()
		page.viewModel.onQueryChange("sala")
		page.viewModel.onQueryChange("sal")
		page.state.isSearching.shouldBeFalse()
		advanceTimeBy(500.milliseconds)
		page.titles.shouldContainExactly("Salt Flats")
		// The rows can go on loading.
		page.source.searches.map { it.query }.shouldContainExactly("sal", "sal")
		page.viewModel.onRowEnd(MediaRow("row0", ""))
		page.source.searches.last().rowEnds.shouldContainExactly("row0")
	}

	pageTest("one source that fails leaves the others alone, and the best match of all is shown") {
		val page = Page(sourceCount = 3)
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		val (first, second, third) = page.sources.map { it.searches.single() }
		first.find("Salt Flats", rank = 12)
		second.fail(Failure.Offline)
		third.find("Salt", rank = 3)
		runCurrent()
		page.results.top?.card?.title shouldBe "Best of row2"
		page.results.rows.map { it.id }.shouldContainExactly("row0", "row1", "row2")
		page.results.notices.keys.shouldContainExactly("row1")
		page.viewModel.retryRow()
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats", "Salt")
	}

	pageTest("rows of a later source wait for the ones above them, so nothing moves") {
		val page = Page(sourceCount = 2)
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		val (first, second) = page.sources.map { it.searches.single() }
		second.find("Saltburn")
		runCurrent()
		page.state.content shouldBe SearchContent.Idle
		first.find("Salt Flats", isComplete = false)
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats")
		first.find("Salt Flats", "The Salt Road")
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats", "The Salt Road", "Saltburn")
	}

	pageTest("a slow second source does not keep the page from saying that nothing was found") {
		val page = Page(sourceCount = 2)
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.source.searches.single().find()
		runCurrent()
		page.state.content shouldBe SearchContent.Idle
		advanceTimeBy(1500.milliseconds)
		page.titles.shouldBeEmpty()
		page.state.isSearching.shouldBeFalse()

		page.sources.last().searches.single().find("Saltburn")
		runCurrent()
		page.titles.shouldContainExactly("Saltburn")
	}

	pageTest("a search that failed is tried again when the page comes back") {
		val page = Page("salt")
		page.viewModel.onShow()
		runCurrent()
		page.source.searches.last().fail(Failure.Offline)
		runCurrent()
		page.viewModel.onHide()
		page.viewModel.onShow()
		runCurrent()
		page.source.searches.size shouldBe 2
	}

	pageTest("offline, and back again") {
		val page = Page()
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.source.searches.last().fail(Failure.Offline)
		runCurrent()
		page.state.content shouldBe SearchContent.Offline

		page.viewModel.retry()
		page.state.content shouldBe SearchContent.Idle
		page.state.isSearching.shouldBeTrue()
		runCurrent()
		page.source.searches.last().find("Salt Flats")
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats")
	}

	pageTest("a session that has ended asks to sign in") {
		val page = Page()
		page.viewModel.onQueryChange("sal")
		advanceTimeBy(500.milliseconds)
		page.source.searches.last().fail(Failure.SignedOut)
		runCurrent()
		page.state.content.shouldBeInstanceOf<SearchContent.Blocked>().notice.kind shouldBe NoticeKind.Locked
	}

	pageTest("a query from outside is searched for as soon as the page opens") {
		val page = Page("salt")
		page.state.isSearching.shouldBeTrue()
		page.viewModel.onShow()
		runCurrent()
		page.source.searches.map { it.query }.shouldContainExactly("salt")
	}

	pageTest("coming back brings the results up to date without a sign of it, and a failure changes nothing") {
		val page = Page("salt")
		page.viewModel.onShow()
		runCurrent()
		page.source.searches.last().find("Salt Flats", "The Salt Road")
		runCurrent()
		page.viewModel.onHide()

		page.clock.advance(Duration.ofMinutes(6))
		page.viewModel.onShow()
		runCurrent()
		page.source.searches.size shouldBe 2
		page.state.isSearching.shouldBeFalse()
		page.source.searches.last().find("Salt Flats", isComplete = false)
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats", "The Salt Road")
		page.source.searches.last().fail(Failure.Offline)
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats", "The Salt Road")

		// The next time it is tried again.
		page.viewModel.onShow()
		runCurrent()
		page.source.searches.last().find("Salt Flats")
		runCurrent()
		page.titles.shouldContainExactly("Salt Flats")
	}

	pageTest("a query is remembered once something was found with it") {
		val page = Page("salt")
		page.state.recent.shouldContainExactly("nightjar")
		page.viewModel.onFound()
		page.state.recent.shouldContainExactly("salt", "nightjar")
		page.viewModel.clearRecent()
		page.state.recent.shouldBeEmpty()
		page.recent.all.shouldBeEmpty()
	}

	pageTest("speech fills the field while it is understood and searches at once when it ends") {
		val page = Page()
		page.viewModel.onSpoken("salt", isFinal = false)
		page.state.query shouldBe "salt"
		page.viewModel.onSpoken("salt road", isFinal = true)
		page.state.query shouldBe "salt road"
		runCurrent()
		page.source.searches.map { it.query }.shouldContainExactly("salt road")
	}

	pageTest("suggestions appear on an empty page and are asked for again when that failed") {
		val page = Page()
		page.suggestions = { throw offline() }
		page.viewModel.onShow()
		runCurrent()
		page.state.suggestions.shouldBeEmpty()

		val card = MediaCard(id(1).toString(), "Salt Flats")
		page.suggestions = {
			SearchAnswer(
				listOf(MediaRow("suggestions", "Suggestions", cards = listOf(card))),
				targets = mapOf(card.id to SearchTarget.InLibrary(item(1, BaseItemKind.MOVIE))),
			)
		}
		page.viewModel.onShow()
		runCurrent()
		page.state.suggestions.single().cards.shouldContainExactly(card)
		(page.viewModel.targetOf(card) as SearchTarget.InLibrary).item.id shouldBe id(1)
	}
})
