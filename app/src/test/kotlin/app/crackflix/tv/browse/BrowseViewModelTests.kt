package app.crackflix.tv.browse

import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.navigation.CategoryKind
import app.crackflix.tv.navigation.LibraryKind
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.FavoritesTab
import app.crackflix.tv.ui.browse.LibraryTab
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.RecommendationDto
import org.jellyfin.sdk.model.api.RecommendationType
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class BrowseViewModelTests : FunSpec({
	val movies = (1..50).map { item(it, BaseItemKind.MOVIE, "Movie $it", userData = userData(favorite = it <= 2)) }
	val series = (1..12).map { item(100 + it, BaseItemKind.SERIES, "Series $it") }
	val genres = listOf(item(200, BaseItemKind.GENRE, "Drama").copy(childCount = 12))

	class Browser {
		val library = PagedLibrary(movies + series).apply {
			select = { request ->
				all.filter { it.type in request.includeItemTypes.orEmpty() }
					.filter { request.isFavorite == null || it.userData?.isFavorite == request.isFavorite }
			}
		}
		val catalog = FakeCatalog().apply { this.genres = genres }
		val preferences = MemoryListPreferences()
		private val text = MediaText(TestStrings, TestClock())
		private val art = ItemArt(testApi())
		private val mapper = MediaMapper(art, text, TestStrings, TestClock())
		private val sources =
			BrowseSources(library, catalog, mapper, BrowseCards(library, mapper, art, text, TestStrings), art, text, TestStrings, preferences)
		private val loaders = PageLoaderFactory(library, DataRefreshService(), TestClock())

		fun library(kind: LibraryKind, tab: LibraryTab? = null) = LibraryViewModel(kind, tab, sources, loaders, preferences, TestStrings)
		fun category(route: Route.Category) = CategoryViewModel(route, sources, loaders, preferences, TestStrings)
		fun favorites() = FavoritesViewModel(sources, loaders, preferences, TestStrings)
	}

	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	test("movies open with what to watch next and why") {
		runTest {
			val browser = Browser()
			browser.library.onResume = { listOf(movies[4]) }
			browser.catalog.recommendations = listOf(
				RecommendationDto(movies.take(6), RecommendationType.SIMILAR_TO_RECENTLY_PLAYED, "Copper Sky", id(4)),
				RecommendationDto(movies.take(3), RecommendationType.HAS_LIKED_DIRECTOR, "Iris Halloran", id(300)),
			)
			val viewModel = browser.library(LibraryKind.Movies)
			viewModel.onShow()
			advanceTimeBy(2.seconds)

			val state = viewModel.state.value
			state.itemCount shouldBe 50
			state.tabs shouldContainExactly listOf(LibraryTab.Recommended, LibraryTab.Library, LibraryTab.Genres, LibraryTab.Collections)
			val rows = (state.listing.content as BrowseContent.Rows).rows
			rows.map { it.title } shouldContainExactly
				listOf("Next up", "Top rated unwatched", "Because you watched Copper Sky", "Directed by Iris Halloran", "Recently added movies")
			rows[0].style shouldBe RowStyle.Landscape
			rows[0].cards.single().playable.shouldBeTrue()
			rows.take(2).map { it.detail } shouldContainExactly listOf("1 movie", "50 movies")
			browser.library.requests.filter { it.limit != 0 }.flatMap { it.filters.orEmpty() } shouldContain ItemFilter.IS_UNPLAYED
		}
	}

	test("recommendations stay in place, and show what was watched since") {
		runTest {
			val browser = Browser()
			val select = browser.library.select
			browser.library.select = { request -> request.ids?.let { ids -> browser.library.all.filter { it.id in ids } } ?: select(request) }
			browser.catalog.recommendations =
				listOf(RecommendationDto(listOf(movies[6], movies[2], movies[4]), RecommendationType.HAS_LIKED_ACTOR, "Mina Okafor", id(302)))
			val viewModel = browser.library(LibraryKind.Movies)
			fun cards() = (viewModel.state.value.listing.content as BrowseContent.Rows).rows.single { it.title == "Starring Mina Okafor" }.cards
			viewModel.onShow()
			advanceTimeBy(2.seconds)
			cards().map { it.title to it.watched } shouldContainExactly
				listOf("Movie 7" to false, "Movie 3" to false, "Movie 5" to false)

			browser.catalog.recommendations =
				listOf(RecommendationDto(movies.take(5), RecommendationType.SIMILAR_TO_LIKED_ITEM, "Copper Sky", id(4)))
			browser.library.all = movies.map { if (it.id == id(3)) it.copy(userData = userData(played = true)) else it }.filter { it.id != id(5) }
			viewModel.tabs.reload()
			advanceTimeBy(2.seconds)
			cards().map { it.title to it.watched } shouldContainExactly listOf("Movie 7" to false, "Movie 3" to true)
		}
	}

	test("a tab and its content change together, and stay loaded") {
		runTest {
			val browser = Browser()
			val viewModel = browser.library(LibraryKind.Movies)
			viewModel.onShow()
			advanceTimeBy(2.seconds)
			viewModel.tabs.select(LibraryTab.Library)
			advanceTimeBy(2.seconds)
			viewModel.state.value.selectedTab shouldBe LibraryTab.Library
			(viewModel.state.value.listing.content as BrowseContent.Items).library.items.size shouldBe 50

			viewModel.tabs.select(LibraryTab.Genres)
			advanceTimeBy(2.seconds)
			(viewModel.state.value.listing.content as BrowseContent.Tiles).tiles.single().detail shouldBe "12 items"
			viewModel.state.value.listing.view.shouldBeEmpty()

			val requests = browser.library.requests.size
			viewModel.tabs.select(LibraryTab.Library)
			advanceTimeBy(2.seconds)
			browser.library.requests.size shouldBe requests
			(viewModel.state.value.listing.content as BrowseContent.Items).library.items.size shouldBe 50
		}
	}

	test("a page can start on another tab and knows how many posters fit") {
		runTest {
			val browser = Browser()
			val viewModel = browser.library(LibraryKind.Shows, LibraryTab.Library)
			viewModel.state.value.selectedTab shouldBe LibraryTab.Library
			viewModel.onShow()
			advanceTimeBy(2.seconds)
			viewModel.state.value.listing.view.single().selected shouldBe setOf("8")
			viewModel.tabs.onView("posters", "10")
			advanceTimeBy(1.seconds)
			viewModel.state.value.listing.view.single().selected shouldBe setOf("10")
			viewModel.state.value.listing.legend shouldBe "All series · sorted by name (A–Z)"
		}
	}

	test("a genre lists its titles and leads back to the genres") {
		runTest {
			val browser = Browser()
			val viewModel = browser.category(Route.Category(LibraryKind.Movies, CategoryKind.Genre, id(200), "Drama"))
			viewModel.onShow()
			advanceTimeBy(2.seconds)
			val state = viewModel.state.value
			state.title shouldBe "Drama movies"
			state.parentTab shouldBe LibraryTab.Genres
			state.listing.legend shouldBe "Genre: Drama · sorted by name (A–Z)"
			state.listing.filter!!.groups.none { it.id == ListFilters.Genre }.shouldBeTrue()
			browser.library.requests.first().genreIds!!.toList() shouldContainExactly listOf(id(200))
		}
	}

	test("favorites hold only favorites, each kind in its own tab") {
		runTest {
			val browser = Browser()
			browser.catalog.people = listOf(item(300, BaseItemKind.PERSON, "Iris Halloran"))
			val viewModel = browser.favorites()
			viewModel.onShow()
			advanceTimeBy(2.seconds)
			val shown = (viewModel.state.value.listing.content as BrowseContent.Items).library.items
			shown.map { it!!.favorite } shouldContainExactly listOf(true, true)

			viewModel.tabs.select(FavoritesTab.Shows)
			advanceTimeBy(2.seconds)
			(viewModel.state.value.listing.content as BrowseContent.Items).library.items.shouldBeEmpty()

			viewModel.tabs.select(FavoritesTab.People)
			advanceTimeBy(2.seconds)
			(viewModel.state.value.listing.content as BrowseContent.Items).library.items.single()!!.title shouldBe "Iris Halloran"
			viewModel.state.value.listing.filter.shouldBeNull()

			browser.library.onItem = { item(300, BaseItemKind.PERSON, "Iris Halloran").copy(productionLocations = listOf("Bergen, Norway")) }
			viewModel.tabs.source.onFocus(id(300).toString())
			advanceTimeBy(2.seconds)
			val details = viewModel.state.value.listing.details!!
			details.facts shouldContainExactly listOf("Bergen, Norway")
			details.chips shouldContainExactly listOf(MetaChip.Label("62 titles"), MetaChip.Label("62 unwatched"))
		}
	}

	test("a profile that was signed out is told so") {
		runTest {
			val browser = Browser()
			browser.catalog.failure = InvalidStatusException(401)
			val viewModel = browser.library(LibraryKind.Movies, LibraryTab.Genres)
			viewModel.tabs.isSignedOut.shouldBeFalse()
			viewModel.onShow()
			advanceTimeBy(2.seconds)
			(viewModel.state.value.listing.content as BrowseContent.Failed).message shouldBe
				"The server no longer accepts this sign-in. Sign in again to continue."
			viewModel.tabs.isSignedOut.shouldBeTrue()
		}
	}
})
