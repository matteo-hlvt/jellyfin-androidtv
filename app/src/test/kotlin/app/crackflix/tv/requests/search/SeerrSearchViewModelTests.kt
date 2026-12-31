package app.crackflix.tv.requests.search

import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.RequestFixture.Companion.BramsAccount
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.search.SearchTarget
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.search.SearchContent
import app.crackflix.tv.ui.search.SearchState
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import java.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

private fun inJellyfin(number: Int, type: BaseItemKind, name: String, tmdbId: Int): BaseItemDto =
	item(number, type, name).copy(providerIds = mapOf("Tmdb" to "$tmdbId"))

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrSearchViewModelTests : FunSpec({
	searchTest("the best match is completed with its details, and the rest follows below") {
		val page = onServer().search
		page.find("ight")
		page.top.card.title shouldBe "Nightjar"
		page.top.caption shouldBe "Movie · From TMDB"
		page.top.facts.shouldContainExactly("2025", "PG-13", "1h 52m", "Thriller · Mystery")
		page.top.chips.shouldContain(MetaChip.Stars("6.9"))
		page.top.chips.shouldContain(MetaChip.Status(RequestStatus.NotInLibrary))
		page.top.buttons.shouldContainExactly("Request", "Details")
		page.targetOf(page.top).route shouldBe Route.SeerrTitle(isMovie = true, 502)

		page.titlesOf("titles").shouldContainExactly("The Lamplighter's Year")
		page.results.rows.single().detail shouldBe "From TMDB · 1 title"
		page.state.value.isSearching.shouldBeFalse()
	}

	searchTest("typing quickly asks once, and blank text not at all") { scope ->
		val page = onServer().search
		listOf(" ", " s", " sa", " sal").forEach {
			page.onQueryChange(it)
			scope.advanceTimeBy(100.milliseconds)
		}
		searches.shouldBeEmpty()
		page.state.value.isSearching.shouldBeTrue()
		scope.advanceTimeBy(500.milliseconds)
		searches.map { it.query["query"] }.shouldContainExactly("sal")

		page.find("sal ")
		page.find("")
		searches shouldHaveSize 1
		page.state.value.content shouldBe SearchContent.Idle
	}

	searchTest("special characters are only characters") {
		val page = onServer().search
		listOf("*", "salt & iron", "50% #1?", "a+b/c", "\"é\"").forEach {
			page.find(it)
			page.results.query shouldBe it
		}
		searches.map { it.query["query"] }.shouldContainExactly("*", "salt & iron", "50% #1?", "a+b/c", "\"é\"")
	}

	searchTest("an answer that arrives after the next letter is dropped") { scope ->
		val page = onServer().search
		seerr.beforeAnswer = { if (it.query["query"] == "night") page.onQueryChange("tide") }
		page.find("night")
		page.state.value.content shouldBe SearchContent.Idle
		scope.advanceTimeBy(500.milliseconds)
		page.top.card.title shouldBe "Tidewater"
	}

	searchTest("a film and a series with the same number are two titles") {
		seerr.addToLibrary("movie", 501, id(1).toString())
		library.all += inJellyfin(1, BaseItemKind.MOVIE, "Salt & Iron", 501)
		seerr.failNext(
			"search",
			searchPage(1, 1, 2, """{"id":501,"mediaType":"tv","name":"Northwind County","firstAirDate":"2021-09-17"}""", movie(501, "Salt & Iron")),
		)
		val page = onServer().search
		page.find("n")
		page.top.card.title shouldBe "Northwind County"
		page.targetOf(page.top).route shouldBe Route.SeerrTitle(isMovie = false, 501)
		page.top.buttons.shouldContainExactly("Request", "Details")
		page.targetOf(page.results.rows.single().cards.single()) shouldBe
			SearchTarget.OnPage(Route.SeerrTitle(isMovie = true, 501))
	}

	searchTest("what the library has can be played, but only when it is certainly the same title") {
		seerr.addToLibrary("movie", 502, id(7).toString())
		library.all += inJellyfin(7, BaseItemKind.MOVIE, "Something else", 9)
		val page = onServer().search
		page.find("nightjar")
		page.top.buttons.shouldContainExactly("Details")

		// The number of the server is outdated, but the library has the title under another one.
		library.all += inJellyfin(8, BaseItemKind.SERIES, "Nightjar", 502)
		library.all += inJellyfin(9, BaseItemKind.MOVIE, "Nightjar", 502)
		page.find("nightja")
		page.top.buttons.shouldContainExactly("Play", "Details")
		page.targetOf(page.top).item?.id shouldBe id(9)
	}

	searchTest("what the server has not noticed in the library yet is there all the same") {
		library.all += inJellyfin(9, BaseItemKind.MOVIE, "Nightjar", 502)
		val page = onServer().search
		page.find("nightjar")
		page.top.buttons.shouldContainExactly("Play", "Details")
		page.top.card.status shouldBe RequestStatus.Available
		page.top.chips.filterIsInstance<MetaChip.Status>().shouldContainExactly(MetaChip.Status(RequestStatus.Available))
	}

	searchTest("a series without episodes in the library can be requested and not played") {
		library.all += inJellyfin(8, BaseItemKind.SERIES, "The Quiet Exchange", 602).copy(recursiveItemCount = 0)
		val page = onServer().search
		page.find("quiet")
		page.top.buttons.shouldContainExactly("Request", "Details")
		page.top.card.status shouldBe RequestStatus.NotInLibrary
		seerr.approve(seerr.addRequest(AnnasAccount, "tv", 602, listOf(1, 2)))
		page.find("quie")
		page.top.buttons.shouldContainExactly("(Approved)", "Details")
	}

	searchTest("the buttons follow from how far a request got") {
		val page = onServer().search
		val request = seerr.addRequest(BramsAccount, "movie", 502)
		page.find("nightjar")
		page.top.buttons.shouldContainExactly("(Requested)", "Details")
		page.top.card.status shouldBe RequestStatus.Requested

		seerr.download(request, 0.5)
		page.find("nightja")
		page.top.buttons.shouldContainExactly("(Downloading)", "Details")

		// The first season is there, the others can still be asked for.
		seerr.addToLibrary("tv", 602, id(5).toString(), seasons = listOf(1))
		library.all += inJellyfin(5, BaseItemKind.SERIES, "The Quiet Exchange", 602)
		page.find("quiet")
		page.top.buttons.shouldContainExactly("Play", "Request more", "Details")
	}

	searchTest("a profile that may not request is not offered it, and nobody is for a blocked title") {
		seerr.blocklist("movie", 503)
		val page = onServer().search
		page.find("lamp")
		page.top.buttons.shouldContainExactly("Details")

		tv.setAccount(AnnasAccount, anna) { copy(permissions = 0) }
		tv.client.connect()
		page.find("nightjar")
		page.top.buttons.shouldContainExactly("Details")
	}

	searchTest("a person is found with what they are known for") {
		val page = onServer().search
		page.find("ilse")
		page.top.caption shouldBe "Person · From TMDB"
		page.top.overview shouldBe "Known for Salt & Iron · The Lamplighter's Year"
		page.targetOf(page.top).route shouldBe Route.SeerrPerson(9001)
	}

	searchTest("more titles are loaded at the end of the row, each of them once") { scope ->
		seerr.failNext("search", searchPage(1, 3, 6, movie(1, "One"), movie(2, "Two"), person(1, "Una")))
		seerr.failNext("search", searchPage(2, 3, 6, person(1, "Una"), person(2, "Unus")))
		seerr.failNext("search", searchPage(3, 3, 6, movie(2, "Two"), movie(3, "Three")))
		val page = onServer().search
		page.find("one")
		page.results.rows.first().detail shouldBe "From TMDB · 6 results"
		repeat(2) { page.onRowEnd(page.results.rows.first()) }
		scope.runCurrent()
		page.titlesOf("titles").shouldContainExactly("Two", "Three")
		page.titlesOf("people").shouldContainExactly("Una", "Unus")
		page.results.rows.first().detail shouldBe "From TMDB · 2 titles"
		searches.map { it.query["page"] }.shouldContainExactly("1", "2", "3")
	}

	searchTest("without a connection the page says so and tries again when asked") { scope ->
		val viewModel = onServer()
		viewModel.connection.value shouldBe "Online"
		val page = viewModel.search
		seerr.failNext("search", Fault.NoConnection)
		page.find("nightjar")
		page.state.value.content shouldBe SearchContent.Offline
		viewModel.connection.value.shouldBeNull()
		viewModel.mustLeave.value.shouldBeFalse()

		page.retry()
		scope.runCurrent()
		page.top.card.title shouldBe "Nightjar"
		viewModel.connection.value shouldBe "Online"
	}

	searchTest("a refresh that fails changes nothing, one that works brings the new state") { scope ->
		val viewModel = onServer()
		val page = viewModel.search
		page.find("ight")
		viewModel.onHide()
		clock.advance(Duration.ofMinutes(6))
		seerr.failNext("search", Fault.NoConnection)
		val before = page.state.value
		viewModel.onShow()
		scope.runCurrent()
		page.state.value shouldBe before

		seerr.addRequest(AnnasAccount, "movie", 502)
		tv.server.onChange()
		scope.runCurrent()
		page.top.buttons.shouldContainExactly("(Requested)", "Details")
		page.titlesOf("titles").shouldContainExactly("The Lamplighter's Year")
	}

	searchTest("details that fail leave what is known and are asked for again") { scope ->
		val viewModel = onServer()
		seerr.failNext("movie/502", Fault.Answer(500, "{}"))
		viewModel.search.find("nightjar")
		viewModel.search.top.buttons.shouldContainExactly("Details")
		viewModel.search.top.facts.shouldContainExactly("2025")
		viewModel.onHide()
		viewModel.onShow()
		scope.runCurrent()
		viewModel.search.top.buttons.shouldContainExactly("Request", "Details")
	}

	searchTest("a profile that is not connected is sent to the section before anything is asked", isLinked = false) { scope ->
		val viewModel = onServer("salt")
		viewModel.mustLeave.value.shouldBeTrue()
		scope.advanceTimeBy(1.seconds)
		searches.shouldBeEmpty()
	}

	searchTest("nothing of the last profile is left after a switch, not even an answer on its way") { scope ->
		seerr.addRequest(AnnasAccount, "movie", 502)
		val viewModel = onServer()
		viewModel.search.find("night")
		viewModel.search.top.buttons.shouldContain("(Requested)")

		seerr.beforeAnswer = { if (it.path == "search") tv.signIn(bram) }
		viewModel.search.find("nightjar")
		viewModel.mustLeave.value.shouldBeTrue()
		viewModel.search.state.value shouldBe SearchState()
		seerr.beforeAnswer = {}
		switchToBram()
		scope.runCurrent()
		viewModel.search.state.value shouldBe SearchState()
		viewModel.onHide()
		viewModel.onShow()
		scope.advanceTimeBy(1.seconds)
		viewModel.search.state.value shouldBe SearchState()

		// The same search in his own name.
		val page = onServer().search
		page.find("night")
		searches.last().accountId shouldBe BramsAccount
	}

	listOf<Pair<String, SearchPages.() -> Unit>>(
		"the session ends" to { seerr.expireSessions() },
		"the gate closes" to { seerr.gateCookie = "closed" },
	).forEach { (what, happen) ->
		searchTest("while somebody types $what") {
			val viewModel = onServer()
			viewModel.search.find("night")
			happen()
			viewModel.search.find("nightjar")
			viewModel.mustLeave.value.shouldBeTrue()
			viewModel.search.state.value shouldBe SearchState()
		}
	}
})
