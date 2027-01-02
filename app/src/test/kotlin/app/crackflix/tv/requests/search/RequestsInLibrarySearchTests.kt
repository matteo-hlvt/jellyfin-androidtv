package app.crackflix.tv.requests.search

import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture.Companion.AnnasAccount
import app.crackflix.tv.requests.anna
import app.crackflix.tv.requests.bram
import app.crackflix.tv.search.SearchTarget
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.search.SearchContent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeFalse
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import org.jellyfin.sdk.model.api.BaseItemKind
import java.time.Duration

@OptIn(ExperimentalCoroutinesApi::class)
class RequestsInLibrarySearchTests : FunSpec({
	searchTest("titles that the library does not have follow below everything it has") {
		library.all += item(1, BaseItemKind.MOVIE, "Midnight Ferry")
		library.all += item(2, BaseItemKind.PLAYLIST, "Night shift")
		seerr.addRequest(AnnasAccount, "movie", 502)
		val page = inLibrary()
		page.find("night")
		page.top.card.title shouldBe "Midnight Ferry"
		page.results.rows.map { it.id }.shouldContainExactly("playlists", "requests")
		val card = page.results.rows.last().cards.single()
		card.title shouldBe "Nightjar"
		card.status shouldBe RequestStatus.Requested
		(page.targetOf(card) as SearchTarget.OnPage).route shouldBe Route.SeerrTitle(isMovie = true, 502)
		// Its details would only be of use for a best match.
		seerr.calls.none { it.path.startsWith("movie/") } shouldBe true
	}

	searchTest("what the library has is not offered again, whether or not the request server knows") {
		seerr.addToLibrary("movie", 503, id(3).toString())
		library.all += item(1, BaseItemKind.MOVIE, "Nightjar").copy(providerIds = mapOf("Tmdb" to "502"))
		val page = inLibrary()
		page.find("ight")
		page.top.card.title shouldBe "Nightjar"
		page.results.rows.shouldBeEmpty()
	}

	searchTest("the best title takes the place of a best match when the library has nothing") { scope ->
		val page = inLibrary()
		page.find("ight")
		page.top.card.title shouldBe "Nightjar"
		page.top.caption shouldBe "Movie · From Seerr"
		page.top.buttons.shouldContainExactly("Request", "Details")
		page.titlesOf("requests").shouldContainExactly("The Lamplighter's Year")

		// Asked for meanwhile, on its own page.
		seerr.addRequest(AnnasAccount, "movie", 502)
		tv.server.onChange()
		scope.runCurrent()
		page.top.buttons.shouldContainExactly("(Requested)", "Details")
	}

	searchTest("a profile that is not connected only notices that the library answers", isLinked = false) {
		library.all += item(1, BaseItemKind.MOVIE, "Midnight Ferry")
		val page = inLibrary()
		page.find("night")
		val calls = seerr.calls.size
		listOf("nigh", "nig", "ni").forEach { page.find(it) }
		page.top.card.title shouldBe "Midnight Ferry"
		page.results.rows.shouldBeEmpty()
		page.state.value.isSearching.shouldBeFalse()
		searches.shouldBeEmpty()
		seerr.calls shouldHaveSize calls
	}

	searchTest("a server without an answer is left alone for a while") {
		library.all += item(1, BaseItemKind.MOVIE, "Midnight Ferry")
		seerr.failNext("search", Fault.NoConnection)
		val page = inLibrary()
		page.find("night")
		page.find("nigh")
		page.top.card.title shouldBe "Midnight Ferry"
		page.results.rows.shouldBeEmpty()
		page.results.notices.size shouldBe 0
		searches shouldHaveSize 1

		clock.advance(Duration.ofMinutes(4))
		page.find("night")
		page.titlesOf("requests").shouldContainExactly("Nightjar")
	}

	searchTest("without the library the rest still works, and without both the page is offline") {
		library.isOffline = true
		val page = inLibrary()
		page.find("night")
		page.results.top.shouldBeNull()
		page.results.notices.keys.shouldContainExactly("matches")
		page.titlesOf("requests").shouldContainExactly("Nightjar")

		seerr.failNext("search", Fault.NoConnection)
		page.find("nigh")
		page.state.value.content shouldBe SearchContent.Offline
	}

	searchTest("the row goes with the profile it was for, and stays through a failed refresh") { scope ->
		library.all += item(1, BaseItemKind.MOVIE, "Midnight Ferry")
		val page = inLibrary()
		page.find("night")
		seerr.failNext("search", Fault.Answer(500, "{}"))
		tv.server.onChange()
		scope.runCurrent()
		page.titlesOf("requests").shouldContainExactly("Nightjar")

		tv.signIn(bram)
		scope.runCurrent()
		page.top.card.title shouldBe "Midnight Ferry"
		page.titlesOf("requests").shouldBeNull()
	}

	searchTest("the row is back when the profile it was for is") { scope ->
		val page = inLibrary()
		page.find("night")
		tv.signIn(bram)
		scope.runCurrent()
		page.results.top.shouldBeNull()

		page.onHide()
		tv.signIn(anna)
		page.onShow()
		scope.runCurrent()
		page.top.card.title shouldBe "Nightjar"
	}
})
