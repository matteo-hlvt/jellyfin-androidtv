package app.crackflix.tv.ui.seerr.link

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.onNodeWithText
import app.crackflix.tv.ui.seerr.browse.SeerrActions
import app.crackflix.tv.ui.seerr.browse.SeerrFixtures
import app.crackflix.tv.ui.seerr.browse.SeerrScreen
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.shell.ProfileBadge
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SeerrAccessScreenTest : ScreenTest() {
	private val maya = LinkProfile(ProfileBadge("Maya"), "tv.example.com")
	private var access by mutableStateOf<SeerrAccess>(SeerrAccess.Checking)
	private val calls = mutableListOf<String>()

	private fun show(initial: SeerrAccess) {
		access = initial
		val actions = SeerrActions(
			access = SeerrAccessActions(
				onCheckAgain = { calls += "check" },
				onConnect = { calls += "connect" },
				onNotNow = { calls += "later" },
				onCancel = { calls += "cancel" },
				onContinue = { calls += "continue" },
			),
		)
		showInShell(RailDestination.Seerr) {
			SeerrScreen(SeerrFixtures.state(SeerrTab.Discover).copy(access = access, connection = null), actions)
		}
	}

	/** @param after how long the next press takes. */
	private fun become(next: SeerrAccess, after: Long = 1_000) {
		compose.runOnUiThread { access = next }
		settle(after)
	}

	@Test
	fun obstaclesExplainThemselvesAndOfferAWayOut() {
		show(SeerrAccess.Checking)
		capture("seerr-access-checking")
		left()
		assertFocused("rail:Seerr")
		right()
		become(SeerrAccess.NotSetUp)
		assertFocused("content:home")
		capture("seerr-access-not-set-up")
		select()
		become(SeerrAccess.Gated(hasExpired = true))
		assertFocused("content:check")
		select()
		assertEquals(listOf("later", "check"), calls)
		capture("seerr-access-expired")
		become(SeerrAccess.Gated(hasExpired = false))
		capture("seerr-access-not-signed-in")
		become(SeerrAccess.WrongServer("Living room"))
		assertFocused("content:home")
		capture("seerr-access-wrong-server")
		become(SeerrAccess.Unusable)
		assertFocused("content:check")
		capture("seerr-access-unusable")
		become(SeerrAccess.Away)
		assertFocused("content:check")
		compose.onNodeWithText("Can’t reach Seerr").assertExists()
		// The TV may have no network at all.
		compose.onNodeWithText("Your library keeps working.").assertDoesNotExist()
		capture("seerr-access-away")
		become(SeerrAccess.Down)
		capture("seerr-access-down")
		up()
		assertFocused("content:check")
		left()
		assertFocused("rail:Seerr")
	}

	@Test
	fun checkingAgainKeepsFocusOnThePageAndLeadsToTheTitles() {
		show(SeerrAccess.Down)
		become(SeerrAccess.Checking)
		become(SeerrAccess.Down)
		assertFocused("content:check")
		become(SeerrAccess.Checking)
		become(SeerrAccess.Ready)
		assertFocused("row-trending:lead")
	}

	@Test
	fun linkingAsksFirstAndShowsItsSteps() {
		show(SeerrAccess.NotLinked(maya))
		assertFocused("content:connect")
		capture("seerr-link")
		select()
		become(SeerrAccess.InProgress(maya))
		assertFocused("content:cancel")
		become(SeerrAccess.InProgress(maya, LinkStep.Approving))
		capture("seerr-link-progress")
		select()
		become(SeerrAccess.Linked(maya))
		assertFocused("content:continue")
		capture("seerr-link-done")
		select()
		become(SeerrAccess.Ready)
		assertFocused("row-trending:lead")
		assertEquals(listOf("connect", "cancel", "continue"), calls)
	}

	@Test
	fun aSecondPressOnConnectDoesNotStopIt() {
		show(SeerrAccess.NotLinked(maya))
		select()
		become(SeerrAccess.InProgress(maya), after = 200)
		select()
		become(SeerrAccess.InProgress(maya, LinkStep.Approving), after = 200)
		assertEquals(listOf("connect"), calls)
		assertFocused("content:cancel")
		select()
		assertEquals("The next step is no new question", listOf("connect", "cancel"), calls)
	}

	@Test
	fun aPressMeantForCancelDoesNotConnectAgain() {
		show(SeerrAccess.InProgress(maya))
		become(SeerrAccess.Failed(maya), after = 200)
		select()
		assertEquals(emptyList<String>(), calls)
		select()
		assertEquals(listOf("connect"), calls)
	}

	@Test
	fun failuresCanBeRepeatedOrLeft() {
		show(SeerrAccess.InProgress(maya, LinkStep.CheckingAccount))
		become(SeerrAccess.Failed(maya, "Quick Connect is turned off on this server. Ask whoever runs it to turn it on, then try again."))
		assertFocused("content:connect")
		capture("seerr-link-failed")
		right()
		select()
		assertEquals(listOf("later"), calls)
		become(SeerrAccess.Mismatch(maya))
		capture("seerr-link-mismatch")
	}

	@Test
	fun anotherProfileStartsOver() {
		show(SeerrAccess.InProgress(maya, LinkStep.Approving))
		become(SeerrAccess.NotLinked(LinkProfile(ProfileBadge("Bartholomew-Alexander the Third")), hasProfileChanged = true))
		assertFocused("content:connect")
		capture("seerr-link-profile-changed")
		become(SeerrAccess.NotLinked(maya, hasEnded = true))
		capture("seerr-link-ended")
	}
}
