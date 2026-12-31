package app.crackflix.tv.requests.section

import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.bram
import app.crackflix.tv.seerr.Credit
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.PersonDetails
import app.crackflix.tv.seerr.fake.Fault
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.RequestStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import java.time.LocalDate
import java.util.UUID

private val SeerrPersonViewModel.cards: List<MediaCard>
	get() = (state.value.credits.content as BrowseContent.Items).library.items.filterNotNull()

@OptIn(ExperimentalCoroutinesApi::class)
class SeerrPersonTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun onTv(block: suspend TestScope.(Section) -> Unit) = runTest {
		RequestFixture(this).use { block(Section(this, it)) }
	}

	test("shows who somebody is and everything they were part of, the newest first") {
		onTv { section ->
			section.tv.link()
			section.seerr.addToLibrary("movie", 503, "${UUID(0, 5)}")
			val page = section.openPerson(9001)
			page.state.value.run {
				breadcrumb shouldContainExactly listOf("Discover", "People", "Ilse Varga")
				summary shouldContainExactly listOf("Actor", "1 in library", "4 on TMDB")
				facts.map { it.label } shouldContainExactly listOf("Born", "Birthplace", "Department", "Known for")
				facts.first().note shouldBe "42"
				facts.last().value shouldBe "Northwind County"
			}
			page.cards.map { it.title } shouldContainExactly listOf("Tidewater", "Salt & Iron", "The Lamplighter's Year", "Northwind County")
			page.cards[2].status shouldBe RequestStatus.Available
			page.cards[1].reflection!!.facts shouldContain "as Marta"

			page.onFocus("movie/501")
			advanceUntilIdle()
			page.state.value.credits.details!!.facts.last() shouldBe "as Marta"
		}
	}

	test("sorts and filters what is there without asking again") {
		onTv { section ->
			section.tv.link()
			section.seerr.addToLibrary("movie", 503, "${UUID(0, 5)}")
			val page = section.openPerson(9001)
			section.seerr.clearRecords()
			page.onSort(page.state.value.credits.sort!!.by("title"))
			page.cards.first().title shouldBe "Northwind County"
			page.onSort(page.state.value.credits.sort!!.by("score"))
			page.cards.map { it.title }.last() shouldBe "Tidewater"

			val filter = page.state.value.credits.filter!!
			filter.groups.map { it.id } shouldContainExactly listOf(PersonFilters.TypeGroup)
			page.onFilter(filter.with(filter.groups.first().choose(PersonFilters.Shows)))
			page.cards.map { it.title } shouldContainExactly listOf("Northwind County", "Tidewater")
			page.onFilter(page.state.value.credits.filter!!.cleared().toggle(PersonFilters.InLibrary))
			page.cards.map { it.title } shouldContainExactly listOf("The Lamplighter's Year")
			page.state.value.credits.filter!!.resultCount shouldBe 1
			section.seerr.calls.isEmpty() shouldBe true

			// The order is remembered, the filter is not.
			section.openPerson(9002).state.value.credits.run {
				sort!!.selected shouldBe "score"
				filter.activeCount shouldBe 0
			}
		}
	}

	test("a title with several roles is there once, and undated ones are last") {
		val dated = title(1).copy(date = LocalDate.of(2001, 1, 1))
		val person = PersonDetails(
			1, "Somebody", "Directing", null, null, null, null, null,
			cast = listOf(Credit(title(2, DisplayStatus.AVAILABLE), "Twin A", 3), Credit(title(2), "Twin B", 1), Credit(dated, "", null)),
			crew = listOf(Credit(title(2), "Director", null), Credit(title(3), "Writer", null)),
		)
		val credits = person.credits
		credits.map { it.title.key.tmdbId } shouldContainExactly listOf(2, 1, 3)
		credits.first().run {
			characters shouldContainExactly listOf("Twin A", "Twin B")
			jobs shouldContainExactly listOf("Director")
			isCast && isCrew shouldBe true
		}
		credits[1].isCrew shouldBe false
		for (isDescending in listOf(true, false)) {
			credits.sortedBy(CatalogSorting(CatalogOrder.Released, isDescending)).map { it.title.key.tmdbId } shouldContainExactly listOf(1, 2, 3)
		}
	}

	test("without access it leaves the explanation to the section") {
		onTv { section ->
			val page = section.openPerson(9001)
			page.hasNoAccess.value shouldBe true
			section.tv.link()
			page.onHide()
			page.onShow()
			page.hasNoAccess.value shouldBe false
			advanceUntilIdle()
			page.state.value.name shouldBe "Ilse Varga"

			section.seerr.gateCookie = "closed"
			page.reload()
			advanceUntilIdle()
			page.hasNoAccess.value shouldBe true
			page.state.value.name shouldBe "Ilse Varga"
		}
	}

	test("failures offer another try, and never take away what is there") {
		onTv { section ->
			section.tv.link()
			section.seerr.failNext("person", Fault.Answer(500, """{"message":"No"}"""))
			val page = section.openPerson(9001)
			page.state.value.credits.content.shouldBeInstanceOf<BrowseContent.Failed>()
			section.seerr.failNext("person", Fault.NoConnection)
			page.reload()
			advanceUntilIdle()
			page.state.value.credits.content shouldBe BrowseContent.Offline
			page.reload()
			advanceUntilIdle()
			page.cards.size shouldBe 4
			section.seerr.failNext("person", Fault.NoConnection)
			page.reload()
			advanceUntilIdle()
			page.cards.size shouldBe 4
		}
	}

	test("nothing of it stays for the next profile") {
		onTv { section ->
			section.tv.link()
			val page = section.openPerson(9001)
			section.tv.signIn(bram)
			advanceUntilIdle()
			page.state.value.name shouldBe ""
			page.state.value.credits.details.shouldBeNull()
			page.hasNoAccess.value shouldBe true
		}
	}
})
