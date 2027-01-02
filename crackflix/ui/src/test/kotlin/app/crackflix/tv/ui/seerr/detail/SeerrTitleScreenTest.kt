package app.crackflix.tv.ui.seerr.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.detail.DetailFixtures
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class SeerrTitleScreenTest : ScreenTest() {
	private val pressed = mutableListOf<String>()
	private var state by mutableStateOf(SeerrDetailFixtures.movie)

	private fun show(
		state: SeerrTitleState,
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
		asks: Boolean = false,
	) {
		this.state = state
		showInShell(RailDestination.Seerr, isRoot = false, appearance, direction) {
			SeerrTitleScreen(
				this.state,
				SeerrTitleActions(
					onPlay = { pressed += "play" },
					onTrailer = { pressed += "trailer $it" },
					onCard = { row, card -> pressed += "${row.id}:${card.id}" },
					onRefresh = { pressed += "refresh" },
					onCancelRequest = { pressed += "cancel" },
					onDialog = { pressed += if (it) "opened" else "closed" },
				),
				asks = asks,
			)
		}
	}

	@Test
	fun matchesTheDrawingOfAMovie() {
		show(SeerrDetailFixtures.movie)
		assertFocused("actions:request")
		capture("26-seerr-movie-detail")
		left()
		assertFocused("rail:Seerr")
		right()
		up()
		assertFocused("actions:request")
		right(3)
		assertFocused("actions:trailer")
		select()
		assertEquals(listOf("trailer t1"), pressed)
	}

	@Test
	fun matchesTheDrawingOfASeries() {
		show(SeerrDetailFixtures.series)
		assertFocused("actions:request")
		capture("29-seerr-series-detail")
		right()
		select()
		assertFocused("list:t1")
		down()
		select()
		assertFocused("actions:trailer")
		assertEquals(listOf("trailer t2"), pressed)
	}

	@Test
	fun rowsScrollThePageAndRestoreTheirCard() {
		show(SeerrDetailFixtures.movie)
		right()
		down()
		assertFocused("row-cast:ilse-marren")
		left()
		assertFocused("rail:Seerr")
		right()
		assertFocused("row-cast:ilse-marren")
		right(2)
		down()
		assertFocused("row-similar:hollow-tide")
		right()
		select()
		capture("seerr-detail-similar")
		down(2)
		assertFocused("row-recommended:r-harrow-sons")
		up(2)
		assertFocused("row-cast:nour-haddad")
		up()
		assertFocused("actions:request")
		assertEquals(listOf("similar:the-people-that-wait"), pressed)
	}

	@Test
	fun matchesTheDrawingOfARequestedMovie() {
		show(SeerrDetailFixtures.requestedMovie)
		assertFocused("actions:status")
		capture("28-seerr-request-entry")
		right()
		assertFocused("actions:trailer")
		capture("28-seerr-request")
	}

	@Test
	fun cancellingNamesTheSeasonsOfTheRequest() {
		fun ask(seasons: String) {
			state = SeerrDetailFixtures.requestedMovie.copy(request = SeerrDetailFixtures.request.copy(seasons = seasons))
		}
		show(SeerrDetailFixtures.requestedMovie)
		ask("2")
		select()
		right()
		select()
		compose.onNodeWithText("Your request for season 2 of", substring = true).assertIsDisplayed()
		ask("1–2")
		settle()
		compose.onNodeWithText("Your request for seasons 1–2 of", substring = true).assertIsDisplayed()
	}

	@Test
	fun aRequestCanBeCancelledAfterConfirmation() {
		show(SeerrDetailFixtures.requestedMovie)
		select()
		assertFocused("buttons:close")
		capture("seerr-detail-status")
		right()
		select()
		assertFocused("buttons:keep")
		compose.onNodeWithText("Your request for Salt & Iron will be withdrawn", substring = true).assertIsDisplayed()
		capture("seerr-detail-cancel")
		back()
		assertFocused("buttons:cancel-request")
		select()
		right()
		select()
		assertEquals(listOf("opened", "cancel"), pressed)

		state = state.copy(request = SeerrDetailFixtures.request.copy(cancellation = Cancellation.Sending))
		settle()
		assertFocused("buttons:close")
		compose.onNodeWithText("Cancelling…").assertIsDisplayed()
		state = state.copy(request = SeerrDetailFixtures.request.copy(cancellation = Cancellation.Failed()))
		settle()
		capture("seerr-detail-cancel-failed")
		state = SeerrDetailFixtures.movie
		settle()
		assertFocused("actions:request")
	}

	@Test
	fun aRequestOfSomebodyElseNamesNobodyAndCannotBeCancelled() {
		val request = RequestInfo(
			steps = listOf(
				RequestStep(RequestStep.Stage.Requested, RequestStep.Progress.Done, "Yesterday"),
				RequestStep(RequestStep.Stage.Approved, RequestStep.Progress.Current),
				RequestStep(RequestStep.Stage.Downloading, RequestStep.Progress.Upcoming),
				RequestStep(RequestStep.Stage.Available, RequestStep.Progress.Upcoming),
			),
			requestedAt = "Yesterday",
			seasons = "3, 4",
		)
		show(SeerrDetailFixtures.series.copy(status = RequestStatus.Requested, request = request))
		assertFocused("actions:status")
		capture("seerr-detail-waiting")
		right()
		assertFocused("actions:request")
		left()
		select()
		right()
		assertFocused("buttons:close")
		capture("seerr-detail-status-other")
		back()
		assertFocused("actions:status")
	}

	@Test
	fun aDeclinedRequestCanBeRepeated() {
		val request = SeerrDetailFixtures.request.copy(
			steps = listOf(
				RequestStep(RequestStep.Stage.Requested, RequestStep.Progress.Done, "3 days ago"),
				RequestStep(RequestStep.Stage.Declined, RequestStep.Progress.Current, "Yesterday"),
			),
			canCancel = false,
		)
		show(SeerrDetailFixtures.movie.copy(status = RequestStatus.Declined, request = request))
		assertFocused("actions:request")
		capture("seerr-detail-declined")
		right()
		assertFocused("actions:status")
	}

	@Test
	fun whatIsInTheLibraryPlays() {
		show(SeerrDetailFixtures.series.copy(status = RequestStatus.PartiallyAvailable, play = "Resume S02 E03"))
		assertFocused("actions:play")
		capture("seerr-detail-partly-available")
		select()
		right()
		assertFocused("actions:request")
		assertEquals(listOf("play"), pressed)
	}

	@Test
	fun anUnknownStatusOffersNoRequest() {
		show(SeerrDetailFixtures.movie.copy(status = RequestStatus.Unknown))
		assertFocused("actions:refresh")
		capture("seerr-detail-unknown")
		select()
		assertEquals(listOf("refresh"), pressed)
	}

	@Test
	fun saysWhyNothingCanBeRequested() {
		show(
			SeerrDetailFixtures.movie.copy(
				menu = null,
				blockedReason = "You've used all 5 movie requests for this week. The next one is free on Monday.",
				trailers = emptyList(),
			),
		)
		assertFocused("actions:refresh")
		capture("seerr-detail-blocked")
		select()
		assertEquals(listOf("refresh"), pressed)
	}

	@Test
	fun whatCanBeWatchedComesBeforeWhatCannotBeRequested() {
		val reason = "The download failed. Ask whoever runs Seerr to look into it."
		val series = SeerrDetailFixtures.series.copy(menu = null, blockedReason = reason)
		show(series.copy(status = RequestStatus.PartiallyAvailable, play = "Resume S02 E03"))
		assertFocused("actions:play")
		capture("seerr-detail-blocked-playable")
		state = SeerrDetailFixtures.movie.copy(status = RequestStatus.Failed, menu = null, blockedReason = reason)
		settle()
		capture("seerr-detail-failed")
		compose.onNodeWithText(reason).assertIsDisplayed()
		assertFocused("actions:trailer")
	}

	@Test
	fun aRequestTellsWhereItStandsItself() {
		val request = SeerrDetailFixtures.request.copy(status = RequestStatus.Downloading)
		show(SeerrDetailFixtures.series.copy(status = RequestStatus.PartiallyAvailable, play = "Resume S02 E03", request = request))
		compose.onNodeWithTag("actions:status").assertTextContains("Downloading")
		capture("seerr-detail-more-underway")
	}

	@Test
	fun asksOnlyWhenItAppears() {
		show(SeerrDetailFixtures.series, asks = true)
		assertFocused("list:all")
		back()
		assertFocused("actions:request")
		state = state.copy(status = RequestStatus.PartiallyAvailable)
		settle()
		assertFocused("actions:request")
		assertEquals(listOf("opened", "closed"), pressed)
	}

	@Test
	fun doesNotAskForWhatCannotBeRequested() {
		show(SeerrDetailFixtures.requestedMovie, asks = true)
		assertFocused("actions:status")
		state = SeerrDetailFixtures.movie
		settle()
		assertFocused("actions:request")
		assertEquals(emptyList<String>(), pressed)
	}

	@Test
	fun sparseAndLongTitlesFit() {
		val info = SeerrDetailFixtures.series.info
		show(
			SeerrDetailFixtures.series.copy(
				info = info.copy(
					title = "The Extraordinary and Mostly Truthful Chronicle of Northwind County",
					facts = emptyList(),
					chips = emptyList(),
					tagline = null,
					overview = DetailFixtures.LongText,
				),
				metadata = SeerrMetadata(network = "The Northern Territories Public Broadcasting Corporation"),
				rows = emptyList(),
			),
		)
		capture("seerr-detail-long")
		up()
		assertFocused("overview:text")
		down(2)
		assertFocused("actions:request")
	}

	@Test
	fun lightAndRightToLeft() {
		show(SeerrDetailFixtures.requestedMovie, CrackflixAppearance(light = true), LayoutDirection.Rtl)
		left()
		assertFocused("actions:trailer")
		capture("seerr-detail-light-rtl")
	}

	@Test
	fun loadingHoldsFocusUntilTheTitleArrives() {
		var isLoading by mutableStateOf(true)
		showInShell(RailDestination.Seerr, isRoot = false) {
			if (isLoading) {
				SeerrTitleLoadingScreen(listOf("Discover", "Movies"))
			} else {
				SeerrTitleScreen(SeerrDetailFixtures.movie, SeerrTitleActions())
			}
		}
		capture("seerr-detail-loading")
		isLoading = false
		settle()
		assertFocused("actions:request")
	}

	@Test
	fun problemsOfferAWayOn() {
		var problem by mutableStateOf(SeerrTitleProblem.Offline)
		showInShell(RailDestination.Seerr, isRoot = false) {
			SeerrTitleProblemScreen(problem, listOf("Discover", "Movies"), onRetry = { pressed += "retry" }, onBack = { pressed += "back" })
		}
		capture("seerr-detail-offline")
		select()
		problem = SeerrTitleProblem.Failed
		settle()
		select()
		problem = SeerrTitleProblem.Missing
		settle()
		select()
		assertEquals(listOf("retry", "retry", "back"), pressed)
		assertFalse("nothing here handles back", back())
	}
}
