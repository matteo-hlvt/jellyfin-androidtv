package app.crackflix.tv.home

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.offline
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.constant.HomeSectionType
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.UserDto

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTests : FunSpec({
	val movies = item(100, BaseItemKind.COLLECTION_FOLDER, "Movies", CollectionType.MOVIES)
	val shows = item(101, BaseItemKind.COLLECTION_FOLDER, "Shows", CollectionType.TVSHOWS)
	val music = item(102, BaseItemKind.COLLECTION_FOLDER, "Music", CollectionType.MUSIC)

	class Environment : HomeEnvironment {
		override var sections = listOf(HomeSectionType.RESUME, HomeSectionType.NEXT_UP, HomeSectionType.LATEST_MEDIA)
		override var nextUpDays = 0
		override var user: UserDto? = null
		override var nowPlaying: BaseItemDto? = null
	}

	class Home {
		val library = FakeLibrary()
		val environment = Environment()
		val clock = TestClock()
		val viewModel by lazy {
			val text = MediaText(TestStrings, clock)
			HomeViewModel(
				library,
				environment,
				MediaMapper(ItemArt(testApi()), text, TestStrings, clock),
				text,
				TestStrings,
				PageLoaderFactory(library, DataRefreshService(), clock),
			)
		}
		val state get() = viewModel.state.value
		val rows get() = state.rows.map { it.title }

		fun cards(row: Int) = state.rows[row].cards.map { it.title }
	}

	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	test("the rows it will ask for have their place from the start") {
		val home = Home()
		home.rows shouldContainExactly listOf("Continue watching", "Next up")
		home.state.rows.all { it.isLoading && it.cards.isEmpty() } shouldBe true
	}

	test("rows follow the profile's own home screen, and empty ones are left out") {
		runTest {
			val home = Home()
			home.environment.sections = listOf(HomeSectionType.LATEST_MEDIA, HomeSectionType.NEXT_UP, HomeSectionType.RESUME)
			home.library.onViews = { listOf(movies, shows) }
			home.library.onResume = { listOf(item(1, BaseItemKind.MOVIE, "Glasshouse")) }
			home.library.onLatest = { if (it == movies.id) listOf(item(2, BaseItemKind.MOVIE), item(3, BaseItemKind.MOVIE)) else emptyList() }
			home.viewModel.onShow()
			advanceUntilIdle()

			home.rows shouldContainExactly listOf("Recently added Movies", "Continue watching")
			home.state.rows.map { it.detail } shouldContainExactly listOf("2 ITEMS", "1 ITEM")
			home.state.rows.none { it.isLoading } shouldBe true
		}
	}

	test("a profile without live TV is not asked about recordings either") {
		runTest {
			val home = Home()
			home.environment.sections = listOf(HomeSectionType.ACTIVE_RECORDINGS, HomeSectionType.LIVE_TV)
			home.viewModel.onShow()
			advanceUntilIdle()
			home.library.calls shouldContainExactly listOf("views")
		}
	}

	test("a row shows nothing while one above it is still loading, so focus starts at the top") {
		runTest {
			val home = Home()
			val resume = CompletableDeferred<List<BaseItemDto>>()
			home.library.onResume = { resume.await() }
			home.library.onNextUp = { listOf(episode(1, series = 9, season = 1, episode = 2)) }
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.rows.flatMap { it.cards }.shouldBeEmpty()

			resume.complete(listOf(item(2, BaseItemKind.MOVIE, "Glasshouse")))
			advanceUntilIdle()
			home.cards(0) shouldContainExactly listOf("Glasshouse")
			home.cards(1) shouldContainExactly listOf("Series 9")
		}
	}

	test("only libraries without a place in the rail get a card") {
		runTest {
			val home = Home()
			home.library.onViews = { listOf(movies, shows, music) }
			home.viewModel.onShow()
			advanceUntilIdle()
			home.rows shouldContainExactly listOf("Libraries")
			home.cards(0) shouldContainExactly listOf("Music")

			// With two movie libraries the rail opens both at once, so each of them needs its own card.
			home.library.onViews = { listOf(movies, item(103, BaseItemKind.COLLECTION_FOLDER, "Kids", CollectionType.MOVIES), shows) }
			home.viewModel.retry()
			advanceUntilIdle()
			home.cards(0) shouldContainExactly listOf("Movies", "Kids")
		}
	}

	test("the audio queue can be reached from Home") {
		runTest {
			val home = Home()
			home.environment.nowPlaying = item(5, BaseItemKind.AUDIO, "Nocturne").copy(mediaType = MediaType.AUDIO)
			home.viewModel.onShow()
			advanceUntilIdle()
			with(home.state.rows.single().cards.single()) {
				title shouldBe "Nocturne"
				meta shouldBe "Now playing"
			}
		}
	}

	test("the hero of an episode describes its series once that is known") {
		runTest {
			val home = Home()
			home.library.onNextUp = { listOf(episode(1, series = 9, season = 1, episode = 2), episode(2, series = 9, season = 1, episode = 3)) }
			home.library.onItems = { request ->
				request.ids?.toList() shouldBe listOf(id(9))
				listOf(item(9, BaseItemKind.SERIES, "Series 9").copy(overview = "What it is about"))
			}
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.rows.single().cards.map { it.reflection?.overview } shouldContainExactly listOf("What it is about", "What it is about")
			home.library.calls.count { it == "items" } shouldBe 1
		}
	}

	test("details load for the card focus rests on, and only for that one") {
		runTest {
			val home = Home()
			home.library.onResume = { listOf(item(1, BaseItemKind.MOVIE), item(2, BaseItemKind.MOVIE), item(3, BaseItemKind.MOVIE)) }
			home.library.onItem = { item(it.leastSignificantBits.toInt(), BaseItemKind.MOVIE).copy(overview = "All of it") }
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.rows.single().cards.forEach(home.viewModel::onFocus)
			advanceUntilIdle()

			home.library.calls.filter { it.startsWith("item ") } shouldContainExactly listOf("item ${id(3)}")
			home.state.details?.id shouldBe id(3).toString()
			home.state.details?.overview shouldBe "All of it"

			home.viewModel.onFocus(home.state.rows.single().cards.first())
			runCurrent()
			home.state.details.shouldBeNull()
		}
	}

	test("without a connection it says so, and tries again on request") {
		runTest {
			val home = Home()
			home.library.onViews = { throw offline() }
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.notice?.kind shouldBe NoticeKind.Offline
			home.rows.shouldBeEmpty()

			home.library.onViews = { listOf(music) }
			home.viewModel.retry()
			home.state.notice.shouldBeNull()
			home.state.rows.all { it.isLoading } shouldBe true
			advanceUntilIdle()
			home.rows shouldContainExactly listOf("Libraries")
		}
	}

	test("a sign-in the server no longer accepts leads to signing in") {
		runTest {
			val home = Home()
			home.library.onViews = { throw InvalidStatusException(401) }
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.notice?.kind shouldBe NoticeKind.Locked
		}
	}

	test("an empty library is not an error") {
		runTest {
			val home = Home()
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.notice?.kind shouldBe NoticeKind.Empty
		}
	}

	test("a failed refresh leaves everything in place and is repeated later") {
		runTest {
			val home = Home()
			home.library.onResume = { listOf(item(1, BaseItemKind.MOVIE, "Glasshouse")) }
			home.library.onNextUp = { listOf(episode(2, series = 9, season = 1, episode = 2)) }
			home.viewModel.onShow()
			advanceUntilIdle()
			val before = home.state.rows

			home.library.onResume = { throw offline() }
			home.library.onNextUp = { throw offline() }
			home.viewModel.retry()
			advanceUntilIdle()
			home.state.rows shouldBe before
			home.state.notice.shouldBeNull()
			home.viewModel.itemOf(before[0].cards[0])?.id shouldBe id(1)

			home.library.onResume = { listOf(item(3, BaseItemKind.MOVIE, "Low Tide")) }
			home.viewModel.onShow()
			advanceUntilIdle()
			// One row is new, the one that failed again is still the old one.
			home.cards(0) shouldContainExactly listOf("Low Tide")
			home.cards(1) shouldContainExactly listOf("Series 9")
			home.viewModel.itemOf(home.state.rows[1].cards[0])?.id shouldBe id(2)
		}
	}

	test("progress made elsewhere shows up without loading placeholders") {
		runTest {
			val home = Home()
			var position = 10 * TicksPerMinute
			home.library.onResume = { listOf(item(1, BaseItemKind.MOVIE, userData = userData(position)).copy(runTimeTicks = 100 * TicksPerMinute)) }
			home.viewModel.onShow()
			advanceUntilIdle()
			home.state.rows.single().cards.single().progress shouldBe 0.1f

			position = 50 * TicksPerMinute
			home.library.changes.emit(Unit)
			runCurrent()
			home.state.rows.single().isLoading shouldBe false
			advanceUntilIdle()
			home.state.rows.single().cards.single().progress shouldBe 0.5f
			home.library.calls shouldContain "resume VIDEO"
		}
	}
})
