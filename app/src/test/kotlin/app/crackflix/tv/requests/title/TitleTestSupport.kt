package app.crackflix.tv.requests.title

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.item.ItemPartsMapper
import app.crackflix.tv.item.ItemText
import app.crackflix.tv.item.SeriesPageMapper
import app.crackflix.tv.item.VersionMapper
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.search.LibraryCopies
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.seerr.detail.RequestMenu
import app.crackflix.tv.ui.seerr.detail.SeerrTitleState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.jellyfin.androidtv.data.model.DataRefreshService
import java.time.Instant
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** The pages of titles on the request server of [tv], and what they tell the rest of the app. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TitlePages(private val scope: TestScope, val tv: RequestFixture) {
	val library = FakeLibrary()

	/** What comes out soon does so from today on. */
	val clock = TestClock(Instant.now())
	val events = mutableListOf<SeerrTitleEvent>()

	/** What the message bar said. Failures start with an exclamation mark. */
	val messages = mutableListOf<String>()

	private val text = MediaText(TestStrings, clock)
	private val itemText = ItemText(TestStrings, text, clock)
	private val art = ItemArt(testApi())
	private val media = MediaMapper(art, text, TestStrings, clock)
	private val itemParts = ItemPartsMapper(media, VersionMapper(TestStrings, itemText), itemText, text, TestStrings)
	private val words = RequestText(TestStrings, text, clock)
	private val mapper = RequestMapper(text)
	private val menus = RequestMenuMapper(mapper, ServiceOptionsMapper(itemText, TestStrings), text, words, TestStrings)
	private val progress = RequestProgressMapper(text, itemText, words)
	private val outcomes = RequestMessages(tv.server)
	private val sender = RequestSender(tv.server, outcomes, OutcomeText(words, TestStrings), scope.backgroundScope)

	init {
		scope.backgroundScope.launch { outcomes.messages.collect { messages += if (it.isFailure) "! ${it.text}" else it.text } }
	}

	fun open(route: Route.SeerrTitle, trailers: Boolean = true): SeerrTitleViewModel {
		val viewModel = SeerrTitleViewModel(
			route = route,
			server = tv.server,
			sender = sender,
			messages = outcomes,
			pages = TitlePageMapper(mapper, menus, progress, words, text, TestStrings),
			menus = menus,
			progress = progress,
			library = PlayableTitles(
				library,
				LibraryCopies(library),
				itemParts,
				SeriesPageMapper(media, art, itemParts, itemText, text, TestStrings),
				TestStrings,
			),
			loaders = PageLoaderFactory(library, DataRefreshService(), clock),
			strings = TestStrings,
			profileName = tv::profileName,
			hasTrailer = { trailers },
		)
		scope.backgroundScope.launch { viewModel.events.collect { events += it } }
		viewModel.onShow()
		wait()
		return viewModel
	}

	/** Lets requests be answered. A page that waits for something keeps asking, so time never stands still. */
	fun wait(time: Duration = 1.seconds) {
		scope.advanceTimeBy(time)
		scope.runCurrent()
	}

	/** Opens the request menu, as the dialog does. */
	fun ask(page: SeerrTitleViewModel): RequestMenu {
		page.actions.onDialog(true)
		page.actions.onMenu()
		wait()
		return checkNotNull(page.state.menu)
	}

	fun close(page: SeerrTitleViewModel) = page.actions.onDialog(false)
}

internal val SeerrTitleViewModel.state: SeerrTitleState get() = (page.value as SeerrTitlePage.Title).state
internal fun SeerrTitleState.row(id: String): MediaRow = rows.single { it.id == id }
