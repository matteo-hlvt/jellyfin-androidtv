package app.crackflix.tv.item

import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.offline
import app.crackflix.tv.ui.detail.DetailProblem
import app.crackflix.tv.ui.detail.DetailSheet
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.maps.shouldNotContainKey
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.PlayMethod
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import java.time.Duration as JavaDuration

@OptIn(ExperimentalCoroutinesApi::class)
class ItemViewModelTests : FunSpec({
	beforeTest { Dispatchers.setMain(StandardTestDispatcher()) }
	afterTest { Dispatchers.resetMain() }

	fun moviePage() = TestItemPage(Route.Item(id(10), BaseItemKind.MOVIE)).apply { library.onItem = { movie(10) } }

	test("a movie that was not started plays, and one that was goes on where it stopped") {
		runTest {
			val new = moviePage().show()
			advanceUntilIdle()
			new.movie.actions.labels shouldContainExactly
				listOf("Play", "Mark as watched", "Add to favorites", "Add to playlist")
			new.viewModel.onAction(ItemAction.Play)

			val started = moviePage()
			started.library.onItem = { movie(10, position = 48 * TicksPerMinute) }
			started.show()
			advanceUntilIdle()
			started.movie.actions.labels.take(2) shouldContainExactly listOf("Resume · 1h 12m left", "Play from the beginning")
			started.movie.info.facts shouldContain "Ends at 21:02"
			started.viewModel.onAction(ItemAction.Play)
			started.viewModel.onAction(ItemAction.Restart)
			advanceUntilIdle()

			new.events shouldContainExactly listOf(ItemEvent.Play(id(10)))
			started.events shouldContainExactly listOf(ItemEvent.Play(id(10)), ItemEvent.Play(id(10), from = Duration.ZERO))
		}
	}

	test("the page is there before its rows, and one that fails is left out") {
		runTest {
			val page = moviePage()
			val similar = CompletableDeferred<Unit>()
			page.repository.onSimilar = { similar.await(); throw offline() }
			page.show()
			page.page.shouldBeInstanceOf<ItemPage.Loading>().breadcrumb shouldContainExactly listOf("Movies")
			advanceUntilIdle()
			page.movie.rows.single { it.id == ItemRow.Similar }.isLoading shouldBe true

			similar.complete(Unit)
			advanceUntilIdle()
			page.movie.rows.single { it.id == ItemRow.Similar }.run { isLoading || cards.isNotEmpty() } shouldBe false

			page.repository.onSimilar = { listOf(movie(11)) }
			page.viewModel.onHide()
			page.viewModel.onShow()
			advanceUntilIdle()
			page.movie.rows.single { it.id == ItemRow.Similar }.cards.size shouldBe 1
		}
	}

	test("a page that cannot be loaded says why and can be tried again") {
		runTest {
			val page = moviePage()
			page.library.onItem = { throw offline() }
			page.show()
			advanceUntilIdle()
			page.page.shouldBeInstanceOf<ItemPage.Problem>().problem shouldBe DetailProblem.Offline

			page.library.onItem = { movie(10) }
			page.viewModel.retry()
			page.page.shouldBeInstanceOf<ItemPage.Loading>()
			advanceUntilIdle()
			page.movie.info.title shouldBe "Glasshouse"
		}
	}

	test("a sign-in the server no longer accepts leads to signing in") {
		runTest {
			val page = moviePage()
			page.library.onItem = { throw InvalidStatusException(401) }
			page.show()
			advanceUntilIdle()
			page.page.shouldBeInstanceOf<ItemPage.Problem>().problem shouldBe DetailProblem.SignedOut
		}
	}

	test("a failed refresh keeps the page, but a removed item does not stay on screen") {
		runTest {
			val page = moviePage().show()
			advanceUntilIdle()
			page.library.onItem = { throw offline() }
			page.library.changes.emit(Unit)
			advanceUntilIdle()
			page.movie.info.title shouldBe "Glasshouse"

			page.library.onItem = { throw InvalidStatusException(404) }
			page.library.changes.emit(Unit)
			advanceUntilIdle()
			page.page.shouldBeInstanceOf<ItemPage.Problem>().problem shouldBe DetailProblem.Removed
		}
	}

	test("marking as watched shows at once, and only the last of several presses counts") {
		runTest {
			val page = moviePage()
			val answer = CompletableDeferred<Unit>()
			page.mutations.onSend = { answer.await() }
			page.show()
			advanceUntilIdle()

			fun isOn() = page.movie.actions.find(ItemAction.Watched)!!.active != null
			page.viewModel.onAction(ItemAction.Watched)
			isOn() shouldBe true
			page.viewModel.onAction(ItemAction.Watched)
			isOn() shouldBe false
			page.viewModel.onAction(ItemAction.Watched)
			page.viewModel.onAction(ItemAction.Watched)
			isOn() shouldBe false

			answer.complete(Unit)
			advanceUntilIdle()
			page.mutations.sent shouldContainExactly listOf("played true", "played false")
			isOn() shouldBe false
			page.events shouldBe emptyList()
		}
	}

	test("a press that waited for the server is not sent for the next profile") {
		runTest {
			val page = moviePage()
			val answer = CompletableDeferred<Unit>()
			page.mutations.onSend = { answer.await() }
			page.show()
			advanceUntilIdle()
			listOf(ItemAction.Watched, ItemAction.Favorite).forEach { action -> repeat(2) { page.viewModel.onAction(action) } }

			page.profile = id(2)
			answer.complete(Unit)
			advanceUntilIdle()
			page.mutations.sent shouldContainExactly listOf("played true", "favorite true")
		}
	}

	test("a change the server refuses is taken back with a message") {
		runTest {
			val page = moviePage()
			page.library.onItem = { movie(10, position = 48 * TicksPerMinute) }
			page.mutations.onSend = { delay(100.milliseconds); throw offline() }
			page.show()
			advanceUntilIdle()

			page.viewModel.onAction(ItemAction.Watched)
			page.viewModel.onAction(ItemAction.Favorite)
			page.movie.actions.first().label shouldBe "Play"
			advanceUntilIdle()
			page.movie.actions.first().label shouldBe "Resume · 1h 12m left"
			page.movie.actions.none { it.active != null } shouldBe true
			page.events shouldContainExactly
				listOf(ItemEvent.Fail(R.string.crackflix_item_watched_failed), ItemEvent.Fail(R.string.crackflix_item_favorite_failed))
		}
	}

	test("an answer from before a press does not undo it") {
		runTest {
			val page = moviePage().show()
			advanceUntilIdle()
			val old = CompletableDeferred<Unit>()
			page.library.onItem = { old.await(); movie(10) }
			page.library.changes.emit(Unit)
			advanceUntilIdle()
			page.viewModel.onAction(ItemAction.Favorite)
			advanceUntilIdle()
			old.complete(Unit)
			advanceUntilIdle()
			page.movie.actions.find(ItemAction.Favorite)!!.isIconFilled shouldBe true
		}
	}

	test("the version the user picks is the one that plays, from where the title was left") {
		runTest {
			val sources = listOf(source(11, "2160p Remux", width = 3840, height = 2160), source(10, "1080p WEB-DL"))
			val page = moviePage()
			page.library.onItem = { item ->
				if (item == id(10)) movie(10, position = 48 * TicksPerMinute).copy(mediaSources = sources) else movie(11).copy(mediaSources = sources)
			}
			page.repository.onPlayMethod = { if (it == sources[0].id) PlayMethod.TRANSCODE else PlayMethod.DIRECT_PLAY }
			page.show()
			advanceUntilIdle()
			page.movie.version!!.run {
				name shouldBe "1080p WEB-DL"
				playMethod shouldBe "Direct play"
				others shouldBe "1 other version"
			}

			page.viewModel.onVersion(sources[0].id!!)
			advanceUntilIdle()
			page.movie.version!!.name shouldBe "2160p Remux"
			page.movie.version!!.playMethod shouldBe "Transcoding"
			page.movie.sheets.getValue(ItemAction.Versions).shouldBeInstanceOf<DetailSheet.Versions>().selected shouldBe sources[0].id
			page.viewModel.onAction(ItemAction.Play)

			page.viewModel.onVersion(sources[1].id!!)
			advanceUntilIdle()
			page.viewModel.onAction(ItemAction.Play)
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.Play(id(11), from = 48.minutes), ItemEvent.Play(id(10)))
		}
	}

	test("the button says where the picked version goes on") {
		runTest {
			val sources = listOf(source(11, "4K"), source(10, "HD"))
			val page = moviePage()
			page.library.onItem = { item ->
				if (item == id(10)) movie(10).copy(mediaSources = sources) else movie(11, position = 90 * TicksPerMinute).copy(mediaSources = sources)
			}
			page.show()
			advanceUntilIdle()
			page.movie.actions.first().label shouldBe "Play"
			page.viewModel.onVersion(sources[0].id!!)
			advanceUntilIdle()
			page.movie.actions.first().label shouldBe "Resume · 30m left"
			page.viewModel.onAction(ItemAction.Play)
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.Play(id(11)))
		}
	}

	test("a version that cannot be loaded leaves the choice as it was") {
		runTest {
			val sources = listOf(source(11, "4K"), source(10, "HD"))
			val page = moviePage()
			page.library.onItem = { if (it == id(10)) movie(10).copy(mediaSources = sources) else throw offline() }
			page.show()
			advanceUntilIdle()
			page.viewModel.onVersion(sources[0].id!!)
			advanceUntilIdle()
			page.movie.version!!.name shouldBe "HD"
			page.events shouldContainExactly listOf(ItemEvent.Fail(R.string.crackflix_item_version_failed))
		}
	}

	test("deleting asks first, leaves the page when it worked and stays when it did not") {
		runTest {
			val page = moviePage()
			page.library.onItem = { movie(10).copy(canDelete = true) }
			page.repository.onDelete = { throw offline() }
			page.show()
			advanceUntilIdle()
			page.movie.sheets.menu() shouldContain ItemAction.Delete
			page.movie.sheets.getValue(ItemAction.Delete).shouldBeInstanceOf<DetailSheet.Confirm>().title shouldBe "Delete Glasshouse?"

			page.viewModel.onAction(ItemAction.Delete)
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.Fail(R.string.crackflix_item_delete_failed))

			page.events.clear()
			page.repository.onDelete = {}
			page.viewModel.onAction(ItemAction.Delete)
			page.viewModel.onAction(ItemAction.Delete)
			advanceUntilIdle()
			page.repository.deleted shouldContainExactly listOf(id(10))
			page.events shouldContainExactly listOf(ItemEvent.Confirm("Glasshouse was deleted"), ItemEvent.Leave)
		}
	}

	test("what this profile may not do is not offered") {
		runTest {
			val page = moviePage().show()
			advanceUntilIdle()
			page.movie.actions.find(ItemAction.More).shouldBeNull()
			page.movie.actions.find(ItemAction.Trailer).shouldBeNull()
			page.movie.sheets shouldNotContainKey ItemAction.Delete
			page.movie.version!!.playMethod.shouldBeNull()
		}
	}

	test("deleting a movie with several versions warns that the others can go too") {
		runTest {
			fun TestItemPage.warning() = movie.sheets.getValue(ItemAction.Delete).shouldBeInstanceOf<DetailSheet.Confirm>().message
			val page = moviePage()
			val sources = listOf(source(10), source(11, width = 3840, height = 2160))
			page.library.onItem = { id -> movie(if (id == id(11)) 11 else 10).copy(canDelete = true, mediaSources = sources) }
			page.show()
			advanceUntilIdle()
			val message = "This removes the files from the server for everyone, usually with all other versions of the movie. It can’t be undone."
			page.warning() shouldBe message
			page.viewModel.onVersion(sources[1].id!!)
			advanceUntilIdle()
			page.warning() shouldBe message

			val single = moviePage()
			single.library.onItem = { movie(10).copy(canDelete = true) }
			single.show()
			advanceUntilIdle()
			single.warning() shouldBe "This removes the files from the server for everyone. It can’t be undone."
		}
	}

	test("extras have a row, and play from it") {
		runTest {
			val page = moviePage()
			page.library.onItem = { movie(10).copy(specialFeatureCount = 1) }
			val answer = CompletableDeferred<Unit>()
			page.repository.onExtras = {
				answer.await()
				listOf(item(30, BaseItemKind.VIDEO, "Deleted scene").copy(runTimeTicks = 3 * TicksPerMinute))
			}
			page.show()
			advanceUntilIdle()
			fun row() = page.movie.rows.single { it.id == ItemRow.Extras }
			row().isLoading shouldBe true
			answer.complete(Unit)
			advanceUntilIdle()
			row().run {
				isLoading shouldBe false
				cards.map { it.title to it.meta } shouldContainExactly listOf("Deleted scene" to "3m")
				page.viewModel.onCard(this, cards.single())
			}
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.Play(id(30)))

			val without = moviePage().show()
			advanceUntilIdle()
			without.movie.rows.single { it.id == ItemRow.Extras }.run { isLoading shouldBe false; cards.size shouldBe 0 }
		}
	}

	test("trailers from the library go before those elsewhere") {
		runTest {
			val page = moviePage()
			page.hasExternalTrailer = true
			page.library.onItem = { movie(10).copy(localTrailerCount = 2) }
			page.repository.onTrailers = { listOf(item(20, BaseItemKind.TRAILER, "Teaser"), item(21, BaseItemKind.TRAILER, "Trailer")) }
			page.show()
			advanceUntilIdle()
			page.movie.sheets.getValue(ItemAction.Trailer).shouldBeInstanceOf<DetailSheet.Trailers>().trailers.map { it.label } shouldContainExactly
				listOf("Teaser", "Trailer")
			page.viewModel.onTrailer(id(21).toString())

			val elsewhere = moviePage()
			elsewhere.hasExternalTrailer = true
			elsewhere.show()
			advanceUntilIdle()
			elsewhere.movie.sheets shouldNotContainKey ItemAction.Trailer
			elsewhere.viewModel.onAction(ItemAction.Trailer)
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.Play(id(21), Duration.ZERO))
			elsewhere.events.single().shouldBeInstanceOf<ItemEvent.ExternalTrailer>()
		}
	}

	test("a trailer that takes long to find does not play once something else does, or the page is gone") {
		runTest {
			val page = moviePage()
			val answer = CompletableDeferred<Unit>()
			page.library.onItem = { movie(10).copy(localTrailerCount = 1) }
			page.repository.onTrailers = { answer.await(); listOf(item(20, BaseItemKind.TRAILER, "Teaser")) }
			page.show()
			advanceUntilIdle()
			page.viewModel.onAction(ItemAction.Trailer)
			advanceUntilIdle()
			page.viewModel.onAction(ItemAction.Play)
			page.viewModel.onAction(ItemAction.Trailer)
			advanceUntilIdle()
			page.viewModel.onHide()
			answer.complete(Unit)
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.Play(id(10)))
		}
	}

	test("playlists load when somebody asks for them") {
		runTest {
			val page = moviePage()
			page.repository.onPlaylists = { throw offline() }
			page.show()
			advanceUntilIdle()
			fun sheet() = page.movie.sheets.getValue(ItemAction.Playlist) as DetailSheet.Playlists
			sheet().run { playlists.shouldBeNull(); hasFailed shouldBe false }

			page.viewModel.playlists.load()
			advanceUntilIdle()
			sheet().hasFailed shouldBe true

			page.repository.onPlaylists = { listOf(item(30, BaseItemKind.PLAYLIST, "Friday night").copy(childCount = 3)) }
			page.viewModel.playlists.load()
			advanceUntilIdle()
			sheet().playlists!!.map { it.label to it.value } shouldContainExactly listOf("Friday night" to "3 items")

			page.viewModel.playlists.addTo(id(30).toString())
			page.viewModel.playlists.create("Rainy days")
			advanceUntilIdle()
			page.repository.added shouldContainExactly listOf(id(30) to id(10))
			page.repository.created shouldContainExactly listOf("Rainy days")
			page.events shouldContainExactly listOf(ItemEvent.Confirm("Added to Friday night"), ItemEvent.Confirm("Added to Rainy days"))
		}
	}

	test("the page starts over after playback, but not after a visit to another page") {
		runTest {
			val page = moviePage().show()
			advanceUntilIdle()
			page.viewModel.onHide()
			page.viewModel.onShow()
			page.movie.visit shouldBe 0

			page.viewModel.onAction(ItemAction.Play)
			page.viewModel.onHide()
			page.clock.advance(JavaDuration.ofMinutes(20))
			page.refresh.lastPlayback = page.clock.instant()
			page.library.onItem = { movie(10, position = 20 * TicksPerMinute) }
			page.viewModel.onShow()
			advanceUntilIdle()
			page.movie.visit shouldBe 1
			page.movie.actions.first().label shouldBe "Resume · 1h 40m left"

			page.viewModel.onHide()
			page.viewModel.onShow()
			page.movie.visit shouldBe 1
		}
	}

	test("an item without a page of its own goes to the original client") {
		runTest {
			val page = TestItemPage(Route.Item(id(10)))
			page.library.onItem = { item(10, BaseItemKind.MUSIC_VIDEO) }
			page.show()
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.OpenOriginal(id(10)))
		}
	}

	test("a page that was marked as watched is loaded again and stays that way") {
		runTest {
			val page = moviePage()
			var data = userData()
			page.library.onItem = { movie(10).copy(userData = data) }
			page.mutations.onSend = { data = data.copy(played = true) }
			page.show()
			advanceUntilIdle()
			page.viewModel.onAction(ItemAction.Watched)
			advanceUntilIdle()
			page.movie.actions.find(ItemAction.Watched)!!.label shouldBe "Mark as not watched"
			page.library.calls.count { it.startsWith("item") } shouldBe 2
		}
	}
})
