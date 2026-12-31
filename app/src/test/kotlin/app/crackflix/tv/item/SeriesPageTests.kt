package app.crackflix.tv.item

import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.offline
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import java.time.LocalDateTime

@OptIn(ExperimentalCoroutinesApi::class)
class SeriesPageTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	val nightjar = item(1, BaseItemKind.SERIES, "Nightjar", userData = userData(unplayed = 3)).copy(recursiveItemCount = 12, childCount = 4)
	val first = season(41)
	val second = season(42)
	val third = season(43)
	val specials = season(40, "Specials")

	fun episodesOf(season: BaseItemDto) = (1..4).map { number ->
		episode(season.indexNumber!! * 100 + number, series = 1, season = season.indexNumber!!, episode = number)
			.copy(seasonId = season.id, runTimeTicks = 48 * TicksPerMinute)
	}

	fun page(route: Route.Item = Route.Item(id(1), BaseItemKind.SERIES)) = TestItemPage(route).apply {
		library.onItem = { if (it == id(1)) nightjar else listOf(first, second, third, specials).first { season -> season.id == it } }
		repository.onSeasons = { listOf(specials, first, second, third) }
		repository.onEpisodes = { id -> episodesOf(listOf(first, second, third, specials).first { it.id == id }) }
	}

	fun TestItemPage.titles() = series.seasons.single { it.id == series.selectedSeason }.episodes?.map { it.id }

	test("the episode that is up next decides the season, the focus and what plays") {
		runTest {
			val page = page()
			page.library.onNextUp = { listOf(episodesOf(second)[2].copy(userData = userData(position = 30 * TicksPerMinute))) }
			page.show()
			advanceUntilIdle()

			page.series.run {
				actions.labels.take(2) shouldContainExactly listOf("Resume S2 E3 · 18m left", "Play from the beginning")
				info.chips.filterIsInstance<MetaChip.Label>().map { it.text } shouldContain "S2 E3 · 18M LEFT"
				info.facts shouldContain "3 seasons · 12 episodes"
				seasons.map { it.label } shouldContainExactly listOf("Season 3", "Season 2", "Season 1", "Specials")
				selectedSeason shouldBe second.id.toString()
				seasons[1].nextEpisode shouldBe id(203).toString()
				facts.last().value shouldBe "9 of 12 watched"
				watched shouldBe .75f
			}
			page.viewModel.onAction(ItemAction.Play)
			page.viewModel.onAction(ItemAction.Shuffle)
			advanceUntilIdle()
			page.events shouldContainExactly
				listOf(ItemEvent.Play(id(203)), ItemEvent.Play(id(1), from = kotlin.time.Duration.ZERO, shuffle = true))
		}
	}

	test("a series nobody started begins with its first episode, also when the server suggests nothing") {
		runTest {
			val page = page()
			page.library.onNextUp = { throw offline() }
			page.show()
			advanceUntilIdle()
			page.series.actions.first().label shouldBe "Play S1 E1"
			page.series.selectedSeason shouldBe first.id.toString()

			// Looking around in another season does not change what the button plays.
			page.viewModel.seasons.open(third.id.toString())
			advanceUntilIdle()
			page.series.actions.first().label shouldBe "Play S1 E1"
		}
	}

	test("a season that is slow does not get in the way of the one opened after it") {
		runTest {
			val page = page()
			val slow = CompletableDeferred<Unit>()
			page.repository.onEpisodes = { season ->
				if (season == second.id) slow.await()
				episodesOf(listOf(first, second, third).first { it.id == season })
			}
			page.show()
			advanceUntilIdle()

			page.viewModel.seasons.open(second.id.toString())
			page.titles().shouldBeNull()
			page.viewModel.seasons.open(third.id.toString())
			advanceUntilIdle()
			page.titles()!!.first() shouldBe id(301).toString()

			slow.complete(Unit)
			advanceUntilIdle()
			page.series.selectedSeason shouldBe third.id.toString()
			page.titles()!!.first() shouldBe id(301).toString()

			// It is there now, without asking again.
			page.viewModel.seasons.open(second.id.toString())
			page.titles()!!.first() shouldBe id(201).toString()
		}
	}

	test("a season that fails says so and can be tried again") {
		runTest {
			val page = page()
			page.repository.onEpisodes = { throw offline() }
			page.show()
			advanceUntilIdle()
			fun season() = page.series.seasons.single { it.id == page.series.selectedSeason }
			season().notice!!.kind shouldBe NoticeKind.Offline

			page.repository.onEpisodes = { episodesOf(first) }
			page.viewModel.seasons.retry(first.id.toString())
			season().run { notice.shouldBeNull(); episodes.shouldBeNull() }
			advanceUntilIdle()
			season().episodes!!.size shouldBe 4
		}
	}

	test("a season knows when only signing in again helps") {
		runTest {
			val page = page().show()
			advanceUntilIdle()
			page.repository.onEpisodes = { throw InvalidStatusException(401) }
			page.viewModel.seasons.open(third.id.toString())
			advanceUntilIdle()
			page.viewModel.seasons.isSignedOut(third.id.toString()) shouldBe true
			page.viewModel.seasons.isSignedOut(first.id.toString()) shouldBe false
		}
	}

	test("a series whose seasons fail keeps its page and offers to try again") {
		runTest {
			val page = page()
			page.repository.onSeasons = { throw offline() }
			page.show()
			advanceUntilIdle()
			page.series.seasons.single().run { id shouldBe page.series.selectedSeason; notice!!.action shouldBe "Try again" }

			page.repository.onSeasons = { listOf(first) }
			page.viewModel.retry()
			advanceUntilIdle()
			page.series.seasons.map { it.label } shouldContainExactly listOf("Season 1")
			page.titles()!!.size shouldBe 4
		}
	}

	test("a refresh stays in the season the user opened, and shows its episodes meanwhile") {
		runTest {
			val page = page().show()
			advanceUntilIdle()
			page.viewModel.seasons.open(third.id.toString())
			advanceUntilIdle()
			page.repository.onEpisodes = { throw offline() }
			page.library.changes.emit(Unit)
			advanceUntilIdle()
			page.series.selectedSeason shouldBe third.id.toString()
			page.titles()!!.size shouldBe 4

			// The other season may have changed too, so it is asked for again without hiding what is known.
			page.repository.onEpisodes = { episodesOf(first).take(2) }
			page.viewModel.seasons.open(first.id.toString())
			page.titles()!!.size shouldBe 4
			advanceUntilIdle()
			page.titles()!!.size shouldBe 2
		}
	}

	test("a season opens its series there, also after a refresh") {
		runTest {
			val routes = listOf(
				Route.Item(second.id),
				Route.Item(second.id, BaseItemKind.SEASON),
				Route.Item(id(1), BaseItemKind.SERIES, second.id),
			)
			for (route in routes) {
				val page = page(route)
				page.library.onNextUp = { listOf(episodesOf(third)[0]) }
				page.show()
				advanceUntilIdle()
				page.series.info.title shouldBe "Nightjar"
				page.series.selectedSeason shouldBe second.id.toString()
				page.library.changes.emit(Unit)
				advanceUntilIdle()
				page.series.selectedSeason shouldBe second.id.toString()
			}
		}
	}

	test("episodes that are still to air or missing cannot be played, but have a page") {
		runTest {
			val page = page()
			val (one, two, three) = episodesOf(first)
			page.repository.onEpisodes = {
				listOf(
					one.copy(userData = userData(played = true)),
					two.copy(locationType = LocationType.VIRTUAL, premiereDate = LocalDateTime.of(2024, 5, 1, 12, 0)),
					three.copy(locationType = LocationType.VIRTUAL, premiereDate = LocalDateTime.of(2026, 6, 1, 12, 0)),
				)
			}
			page.show()
			advanceUntilIdle()
			val cards = page.series.seasons.single { it.id == first.id.toString() }.episodes!!
			cards.map { it.detail } shouldContainExactly listOf("48m", "Missing", "Airs Jun 1, 2026")
			cards.map { it.unavailable } shouldContainExactly listOf(false, true, true)

			page.viewModel.onEpisode(cards[0].id)
			page.viewModel.onEpisode(cards[2].id)
			page.viewModel.onEpisode(cards[0].id, details = true)
			advanceUntilIdle()
			page.events.map { it::class } shouldContainExactly listOf(ItemEvent.Play::class, ItemEvent.OpenItem::class, ItemEvent.OpenItem::class)
		}
	}
})
