package app.crackflix.tv.requests.search

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.offline
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.bram
import app.crackflix.tv.search.LibrarySearch
import app.crackflix.tv.search.RecentSearches
import app.crackflix.tv.search.SearchAnswer
import app.crackflix.tv.search.SearchTarget
import app.crackflix.tv.search.SearchViewModel
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.search.SearchContent
import app.crackflix.tv.ui.search.TopResult
import io.kotest.core.spec.style.scopes.FunSpecRootScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds

/** A library that can be searched by name. */
internal class NamedLibrary : FakeLibrary() {
	val all = mutableListOf<BaseItemDto>()
	var isOffline = false

	override suspend fun item(id: UUID) = if (isOffline) throw offline() else all.firstOrNull { it.id == id } ?: throw offline()

	override suspend fun items(request: GetItemsRequest): BaseItemDtoQueryResult {
		if (isOffline) throw offline()
		val found = all.filter { it.type in request.includeItemTypes.orEmpty() }
			.filter { it.name.orEmpty().contains(request.searchTerm!!, ignoreCase = true) }
		return BaseItemDtoQueryResult(found, found.size, 0)
	}
}

private object NoRecentSearches : RecentSearches {
	override val all = emptyList<String>()
	override fun remember(query: String) = Unit
	override fun clear() = Unit
}

/** Both search pages of a television on which Anna is signed in. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class SearchPages(private val scope: TestScope, val tv: RequestFixture) {
	val library = NamedLibrary()
	val clock = TestClock()
	private val text = MediaText(TestStrings, clock)
	private val results = RequestResults(RequestMapper(text), TestStrings)
	private val copies = LibraryCopies(library)
	private val loaders = PageLoaderFactory(library, DataRefreshService(), clock)

	val seerr get() = tv.seerr
	val searches get() = seerr.calls.filter { it.path == "search" }

	fun onServer(query: String = "") = SeerrSearchViewModel(
		SearchViewModel(
			query,
			listOf(RequestSearch(tv.server, results, copies, TestStrings)),
			{ SearchAnswer() },
			NoRecentSearches,
			TestStrings,
			loaders,
			tv.server.changes,
		),
		tv.server,
		TestStrings,
	).also { it.onShow() }.also { scope.runCurrent() }

	fun inLibrary(query: String = ""): SearchViewModel {
		val art = ItemArt(testApi())
		val source = LibrarySearch(library, MediaMapper(art, text, TestStrings, clock), art, text, TestStrings)
		val access = QuietRequestAccess(tv.server, scope.backgroundScope, clock)
		return SearchViewModel(
			query,
			listOf(source, RequestSearch(tv.server, results, copies, TestStrings, access)),
			{ SearchAnswer() },
			NoRecentSearches,
			TestStrings,
			loaders,
			tv.server.changes,
		).also { it.onShow() }.also { scope.runCurrent() }
	}

	/** Types [query] and waits for everything there is to find. */
	fun SearchViewModel.find(query: String) {
		onQueryChange(query)
		scope.advanceTimeBy(500.milliseconds)
	}
}

internal val SearchViewModel.results get() = state.value.content as SearchContent.Results
internal val SearchViewModel.top get() = results.top!!
internal fun SearchViewModel.titlesOf(row: String) = results.rows.find { it.id == row }?.cards?.map { it.title }
internal fun SearchViewModel.targetOf(top: TopResult) = targetOf(top.card) as SearchTarget.OnPage
internal val TopResult.buttons get() = actions.map { if (it.enabled) it.label else "(${it.label})" }

/** What the server says about a list that is longer than the invented catalogue. */
internal fun searchPage(page: Int, of: Int, total: Int, vararg results: String) =
	Fault.Answer(200, """{"page":$page,"totalPages":$of,"totalResults":$total,"results":[${results.joinToString()}]}""")

internal fun movie(id: Int, title: String) = """{"id":$id,"mediaType":"movie","title":"$title","releaseDate":"2020-01-01"}"""
internal fun person(id: Int, name: String) = """{"id":$id,"mediaType":"person","name":"$name"}"""

@OptIn(ExperimentalCoroutinesApi::class)
internal fun FunSpecRootScope.searchTest(
	name: String,
	isLinked: Boolean = true,
	block: suspend SearchPages.(TestScope) -> Unit,
) = test(name) {
	val dispatcher = StandardTestDispatcher()
	Dispatchers.setMain(dispatcher)
	try {
		runTest(dispatcher) {
			RequestFixture(this).use { tv ->
				if (isLinked) tv.link()
				SearchPages(this, tv).block(this)
			}
		}
	} finally {
		Dispatchers.resetMain()
	}
}

/** Bram takes over the television and connects his own account. */
internal suspend fun SearchPages.switchToBram() {
	tv.signIn(bram)
	tv.link()
}
