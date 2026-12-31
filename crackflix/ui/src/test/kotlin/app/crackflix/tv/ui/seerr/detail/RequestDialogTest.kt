package app.crackflix.tv.ui.seerr.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Test

class RequestDialogTest : ScreenTest() {
	private val sent = mutableListOf<Set<String>>()
	private val events = mutableListOf<String>()
	private var state by mutableStateOf(SeerrDetailFixtures.movie)

	/** Shows the page and opens the request menu. */
	private fun open(
		state: SeerrTitleState,
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
	) {
		this.state = state
		showInShell(RailDestination.Seerr, isRoot = false, appearance, direction) {
			SeerrTitleScreen(
				this.state,
				SeerrTitleActions(
					onMenu = { events += "menu" },
					onOption = { kind, id -> events += "$kind $id" },
					onNotify = { events += "notify $it" },
					onRequest = { sent += it },
					onCheckRequest = { events += "check" },
				),
			)
		}
		select()
	}

	private fun submission(value: RequestSubmission) {
		state = state.copy(submission = value)
		settle()
	}

	private fun series(choice: SeasonChoice) = SeerrDetailFixtures.series.let { it.copy(menu = it.menu?.copy(seasons = choice)) }

	@Test
	fun matchesTheDrawingOfTheMovieMenu() {
		open(SeerrDetailFixtures.movie)
		assertFocused("list:Quality")
		capture("27-seerr-movie-request-menu")
		up()
		left()
		assertFocused("list:Quality")
		right()
		select()
		assertFocused("list:hd")
		capture("seerr-request-quality")
		back()
		assertFocused("list:Quality")
		select()
		down(2)
		select()
		down(3)
		assertFocused("list:notify")
		left()
		down()
		assertFocused("buttons:confirm")
		capture("seerr-request-confirm")
		left()
		assertFocused("buttons:cancel")
		up()
		assertFocused("list:notify")
		assertEquals(listOf("menu", "Quality hd", "Quality any", "Quality any", "notify false"), events)
		back()
		assertFocused("actions:request")
		select()
		assertFocused("list:Quality")
	}

	@Test
	fun withoutOptionsOnlyTheConfirmationIsLeft() {
		open(SeerrDetailFixtures.movie.copy(menu = SeerrDetailFixtures.plainMenu))
		assertFocused("buttons:confirm")
		capture("seerr-request-plain")
		up()
		right()
		assertFocused("buttons:confirm")
		select()
		assertEquals(listOf(emptySet<String>()), sent)
	}

	@Test
	fun factsAreSkippedAndLoadingOptionsHoldTheRequestBack() {
		val menu = SeerrDetailFixtures.menu
		open(
			SeerrDetailFixtures.movie.copy(
				menu = menu.copy(
					quality = RequestOption("2160p Remux"),
					rootFolder = RequestOption(null),
					notify = null,
					terms = RequestTerms.Quota("3 of 5 movies left this week"),
				),
			),
		)
		assertFocused("list:RootFolder")
		capture("seerr-request-loading")
		select()
		down(2)
		assertFocused("buttons:cancel")
		right()
		assertFocused("buttons:cancel")
		state = state.copy(menu = menu)
		settle()
		right()
		assertFocused("buttons:confirm")
	}

	@Test
	fun aRequestIsSentOnceAndClosesTheMenuWhenItArrives() {
		open(SeerrDetailFixtures.movie.copy(menu = SeerrDetailFixtures.plainMenu))
		select()
		select()
		assertEquals("requests", 1, sent.size)
		submission(RequestSubmission.Sending)
		select()
		assertFocused("buttons:confirm")
		capture("seerr-request-sending")
		assertEquals("requests", 1, sent.size)
		state = SeerrDetailFixtures.requestedMovie.copy(submission = RequestSubmission.Submitted)
		settle()
		assertFocused("actions:status")
	}

	@Test
	fun anImpatientPressDoesNotRepeatARequestThatFailed() {
		open(SeerrDetailFixtures.movie.copy(menu = SeerrDetailFixtures.plainMenu))
		select()
		submission(RequestSubmission.Sending)
		state = state.copy(submission = RequestSubmission.NotArrived)
		settle(200)
		select()
		assertEquals("requests", 1, sent.size)
		assertFocused("buttons:confirm")
		select()
		assertEquals("requests", 2, sent.size)
	}

	@Test
	fun aTimeoutIsCheckedAndNeverRepeatedByItself() {
		open(SeerrDetailFixtures.movie)
		up()
		down(4)
		select()
		submission(RequestSubmission.Checking)
		assertFocused("buttons:confirm")
		capture("seerr-request-checking")
		up()
		select()
		submission(RequestSubmission.Unverified)
		capture("seerr-request-unverified")
		select()
		assertEquals("check", events.last())
		submission(RequestSubmission.Checking)
		assertEquals("requests", 1, sent.size)
		submission(RequestSubmission.NotArrived)
		assertFocused("buttons:confirm")
		capture("seerr-request-not-arrived")
		select()
		assertEquals("requests", 2, sent.size)
	}

	@Test
	fun failuresSayWhyAndOnlyOfferWhatCanWork() {
		open(SeerrDetailFixtures.movie.copy(menu = SeerrDetailFixtures.plainMenu))
		select()
		submission(RequestSubmission.Failed(RequestFailure.Declined, "No download server is set up for 4K movies."))
		assertFocused("buttons:confirm")
		capture("seerr-request-declined")
		select()
		assertEquals("requests", 2, sent.size)
		submission(RequestSubmission.Failed(RequestFailure.QuotaReached))
		assertFocused("buttons:cancel")
		capture("seerr-request-quota")
		right()
		assertFocused("buttons:cancel")
		select()
		assertFocused("actions:request")
	}

	@Test
	fun aChangedProfileClosesTheMenu() {
		open(SeerrDetailFixtures.movie)
		select()
		submission(RequestSubmission.ProfileChanged)
		assertFocused("actions:request")
		// What happened to the last request does not get in the way of the next one.
		select()
		assertFocused("list:Quality")
	}

	@Test
	fun matchesTheDrawingOfTheSeriesMenu() {
		open(SeerrDetailFixtures.series.copy(status = RequestStatus.PartiallyAvailable))
		assertFocused("list:all")
		capture("30-seerr-series-request-menu")
		up()
		down()
		assertFocused("list:s3")
		left()
		select()
		left()
		left()
		down()
		select()
		capture("seerr-request-none")
		down(3)
		assertFocused("buttons:cancel")
		up(5)
		assertFocused("list:all")
		right()
		compose.onNodeWithText("Request 3 seasons").assertIsDisplayed()
		capture("seerr-request-all")
		left()
		down(3)
		right()
		compose.onNodeWithTag("list:s0").assertIsOn()
		compose.onNodeWithTag("list:s4").assertIsOff()
		compose.onNodeWithText("Request 1 season").assertIsDisplayed()
		down(2)
		select()
		assertEquals(listOf(setOf("s0")), sent)
	}

	@Test
	fun requestOptionsOfASeriesOpenOnTop() {
		open(SeerrDetailFixtures.series)
		down(4)
		assertFocused("list:options")
		select()
		assertFocused("list:Quality")
		capture("seerr-request-options")
		right()
		assertEquals(listOf("menu", "Quality uhd"), events)
		down()
		assertFocused("buttons:done")
		select()
		assertFocused("list:options")
	}

	@Test
	fun theTallestDialogFits() {
		val menu = SeerrDetailFixtures.series.menu?.copy(terms = RequestTerms.NeedsApproval)
		val info = SeerrDetailFixtures.series.info.copy(title = "The Extraordinary and Mostly Truthful Chronicle of Northwind County")
		open(SeerrDetailFixtures.series.copy(info = info, menu = menu))
		down(5)
		select()
		submission(RequestSubmission.Checking)
		capture("seerr-request-series-checking")
		val reason = "The download server has no root folder for series in this language. ".repeat(2)
		submission(RequestSubmission.Failed(RequestFailure.Declined, reason))
		capture("seerr-request-tall")
	}

	@Test
	fun lightAndRightToLeft() {
		open(SeerrDetailFixtures.series, CrackflixAppearance(light = true), LayoutDirection.Rtl)
		down()
		right()
		compose.onNodeWithTag("list:s3").assertIsOff()
		left()
		compose.onNodeWithTag("list:s3").assertIsOn()
		capture("seerr-request-light-rtl")
	}

	@Test
	fun manySeasonsScrollInsideTheDialog() {
		open(series(SeerrDetailFixtures.manySeasons).let { it.copy(menu = it.menu?.copy(terms = RequestTerms.NeedsApproval)) })
		assertFocused("list:all")
		down()
		assertFocused("list:s10")
		capture("seerr-request-many")
		down(12)
		assertFocused("list:s22")
		capture("seerr-request-many-end")
		up(13)
		assertFocused("list:all")
		capture("seerr-request-many-top")
	}

	@Test
	fun aLimitHoldsBackWhatIsTooMuch() {
		open(series(SeerrDetailFixtures.seasons.copy(limit = 1)))
		capture("seerr-request-limit")
		down(5)
		assertFocused("buttons:cancel")
		up(3)
		select()
		down(4)
		assertFocused("buttons:confirm")
	}

	@Test
	fun aProfileWithoutOptionsIsNamedAboveTheSeasons() {
		val statuses = listOf(
			SeasonStatus.Partial, SeasonStatus.Failed, SeasonStatus.Unknown, SeasonStatus.Downloading, SeasonStatus.NotRequested,
		)
		val choice = SeasonChoice(
			statuses.mapIndexed { index, status ->
				RequestSeason("s$index", "Season ${index + 1}", status, isRequestable = status == SeasonStatus.NotRequested, 8)
			},
		)
		val menu = SeerrDetailFixtures.plainMenu.copy(profile = "Alexandra · alexandra.the.great on Seerr", seasons = choice)
		open(SeerrDetailFixtures.series.copy(status = RequestStatus.PartiallyAvailable, menu = menu))
		capture("seerr-request-series-plain")
		compose.onNodeWithText("Request as Alexandra", substring = true, ignoreCase = true).assertIsDisplayed()
	}

	@Test
	fun serversThatWantTheWholeSeriesGetIt() {
		open(series(SeerrDetailFixtures.seasons.copy(allowsPartial = false)))
		assertFocused("list:options")
		capture("seerr-request-whole")
		down()
		select()
		assertEquals(listOf(setOf("s3", "s4", "s0")), sent)
	}
}
