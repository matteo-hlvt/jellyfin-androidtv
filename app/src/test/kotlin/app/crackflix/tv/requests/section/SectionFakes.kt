package app.crackflix.tv.requests.section

import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.browse.MemoryListPreferences
import app.crackflix.tv.item.ItemText
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.LinkOffer
import app.crackflix.tv.seerr.fake.FakeCall
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.seerr.browse.SeerrState
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.seerr.link.LinkProfile
import app.crackflix.tv.ui.shell.ProfileBadge
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import java.time.LocalDate

/** The pages of the section on the television of [RequestFixture]. */
@OptIn(ExperimentalCoroutinesApi::class)
internal class Section(private val scope: TestScope, val tv: RequestFixture, private val server: RequestServer = tv.server) {
	val clock = TestClock()
	val preferences = MemoryListPreferences()
	private val connected = ConnectedProfiles()
	private val text = MediaText(TestStrings, clock)
	private val mapper = RequestMapper(text)
	private val facts = object : ProfileFacts {
		override val serverName = "Living room"
		override fun describe(offer: LinkOffer) = LinkProfile(ProfileBadge(offer.profileName), serverName)
	}
	val seerr get() = tv.seerr

	fun open(tab: SeerrTab = SeerrTab.Discover) = SeerrViewModel(
		first = tab,
		server = server,
		preferences = preferences,
		strings = TestStrings,
		clock = clock,
		listOf = SectionLists(mapper, text, TestStrings, preferences) { LocalDate.now(clock) }::of,
	) { pageScope: CoroutineScope, onLogin ->
		SectionAccess(server.client, pageScope, scope, TestStrings, connected, facts, onLogin)
	}.also {
		it.onShow()
		scope.settle()
	}

	/** Opens the section for whoever is signed in, and connects them first. */
	suspend fun openLinked(tab: SeerrTab = SeerrTab.Discover): SeerrViewModel {
		tv.link()
		seerr.clearRecords()
		return open(tab)
	}

	fun openPerson(id: Int) = SeerrPersonViewModel(
		id, server, SeerrPersonMapper(mapper, ItemText(TestStrings, text, clock), text, TestStrings), preferences, TestStrings, clock,
	).also {
		it.onShow()
		scope.advanceUntilIdle()
	}

	fun calls(path: String): List<FakeCall> = seerr.calls.filter { it.path == path }
}

/** Lets everything be answered. My requests keep asking while one of them is on its way, so time never stands still. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.settle() {
	advanceTimeBy(30.seconds)
	runCurrent()
}

/** Everything the page showed while [block] ran and until it had come to rest. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.during(page: SeerrViewModel, block: () -> Unit): List<SeerrState> {
	val states = mutableListOf<SeerrState>()
	val watching = backgroundScope.launch(Dispatchers.Unconfined) { page.state.collect(states::add) }
	block()
	settle()
	watching.cancel()
	return states
}

internal val SeerrViewModel.cards: List<MediaCard?>
	get() = (state.value.listing.content as BrowseContent.Items).library.items

internal val SeerrViewModel.titles get() = cards.map { it?.title }

internal val SeerrViewModel.rows get() = (state.value.listing.content as BrowseContent.Rows).rows
