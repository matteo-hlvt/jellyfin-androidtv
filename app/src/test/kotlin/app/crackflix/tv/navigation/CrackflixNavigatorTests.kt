package app.crackflix.tv.navigation

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStoreOwner
import app.crackflix.tv.id
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.shell.RailDestination
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import kotlinx.serialization.json.Json
import org.jellyfin.sdk.model.api.BaseItemKind

class TestViewModel : ViewModel() {
	var isCleared = false

	override fun onCleared() {
		isCleared = true
	}
}

class CrackflixNavigatorTests : FunSpec({
	fun ViewModelStoreOwner.viewModel() = ViewModelProvider.create(this, object : ViewModelProvider.Factory {
		@Suppress("UNCHECKED_CAST")
		override fun <T : ViewModel> create(modelClass: Class<T>) = TestViewModel() as T
	})[TestViewModel::class]

	fun CrackflixNavigator.routes() = entries.map { it.route }

	fun startingAt(route: Route) = CrackflixNavigator(SavedStateHandle(mapOf(CrackflixNavigator.ArgumentRoute to Json.encodeToString(route))))

	test("it starts on Home, or on the page it was asked for") {
		CrackflixNavigator(SavedStateHandle()).routes() shouldContainExactly listOf(Route.Home)
		startingAt(Route.Search("dune")).routes() shouldContainExactly listOf(Route.Search("dune"))
	}

	test("the rail closes everything except Home") {
		val navigator = CrackflixNavigator(SavedStateHandle())
		val home = navigator.current
		navigator.openRoot(Route.Movies())
		navigator.open(Route.Item(id(1)))
		navigator.destination shouldBe RailDestination.Movies
		navigator.isRoot shouldBe false

		navigator.openRoot(Route.Shows())
		navigator.routes() shouldContainExactly listOf(Route.Home, Route.Shows())
		navigator.isRoot shouldBe true

		navigator.openRoot(Route.Home)
		navigator.entries shouldContainExactly listOf(home)
		navigator.canGoBack shouldBe false
	}

	test("Home is there to return to even when another page came first") {
		val navigator = startingAt(Route.Search("dune"))
		navigator.openRoot(Route.Settings())
		navigator.routes() shouldContainExactly listOf(Route.Home, Route.Settings())
	}

	test("BACK closes one page at a time") {
		val navigator = CrackflixNavigator(SavedStateHandle())
		navigator.open(Route.Item(id(1)))
		navigator.open(Route.Item(id(2)))
		navigator.back() shouldBe true
		navigator.current.route shouldBe Route.Item(id(1))
		navigator.back() shouldBe true
		navigator.back() shouldBe false
		navigator.routes() shouldContainExactly listOf(Route.Home)
	}

	test("opening the page that is already open does nothing") {
		val navigator = CrackflixNavigator(SavedStateHandle())
		navigator.open(Route.Item(id(1)))
		navigator.open(Route.Item(id(1)))
		navigator.entries.size shouldBe 2
	}

	test("a page can be opened again further down, with its own state") {
		val navigator = CrackflixNavigator(SavedStateHandle())
		navigator.open(Route.Item(id(1)))
		navigator.open(Route.SeerrPerson(7))
		navigator.open(Route.Item(id(1)))
		navigator.entries.map { it.id }.distinct().size shouldBe 4
	}

	test("the pages survive the process") {
		val saved = SavedStateHandle()
		val navigator = CrackflixNavigator(saved)
		val season = Route.Item(id(1), BaseItemKind.SERIES, season = id(2))
		listOf(
			Route.Category(LibraryKind.Shows, CategoryKind.Genre, id(3), "Sci-Fi & Fantasy"),
			season,
			Route.SeerrSearch("dune"),
			Route.Seerr(SeerrTab.Requests),
			Route.Settings(SettingsSectionId.Requests),
			Route.SeerrTitle(isMovie = true, tmdbId = 438631, asks = true),
			Route.SeerrPerson(1190668),
		).forEach(navigator::open)

		val values = saved.keys().associateWith { saved.get<Any?>(it) }
		CrackflixNavigator(SavedStateHandle(values)).entries shouldContainExactly navigator.entries
	}

	test("pages of a version that no longer exist lead to Home") {
		CrackflixNavigator(SavedStateHandle(mapOf("entries" to """[{"id":3,"route":{"type":"gone"}}]"""))).routes() shouldContainExactly
			listOf(Route.Home)
	}

	test("every page keeps its view models until it is closed") {
		val navigator = CrackflixNavigator(SavedStateHandle())
		val home = navigator.ownerOf(navigator.current).viewModel()
		navigator.open(Route.Item(id(1)))
		val detail = navigator.ownerOf(navigator.current).viewModel()
		navigator.ownerOf(navigator.current).viewModel() shouldBeSameInstanceAs detail

		navigator.back()
		detail.isCleared shouldBe false
		navigator.clearClosed()
		detail.isCleared shouldBe true
		home.isCleared shouldBe false
		navigator.ownerOf(navigator.current).viewModel() shouldBeSameInstanceAs home
	}
})
