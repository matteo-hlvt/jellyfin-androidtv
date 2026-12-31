package app.crackflix.tv.ui.settings

import android.os.SystemClock
import android.view.KeyEvent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.settings.SettingsSectionId.About
import app.crackflix.tv.ui.settings.SettingsSectionId.Advanced
import app.crackflix.tv.ui.settings.SettingsSectionId.Appearance
import app.crackflix.tv.ui.settings.SettingsSectionId.HomeScreen
import app.crackflix.tv.ui.settings.SettingsSectionId.Requests
import app.crackflix.tv.ui.settings.SettingsSectionId.Server
import app.crackflix.tv.ui.settings.SettingsSectionId.Subtitles
import app.crackflix.tv.ui.settings.SettingsSectionId.Update
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAccent
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsScreenTest : ScreenTest() {
	private var state by mutableStateOf(SettingsFixtures.state())
	private val events = mutableListOf<String>()

	private val actions = SettingsActions(
		onSection = { events += "section $it" },
		onToggle = { id, checked -> events += "$id $checked" },
		onChoose = { id, option -> events += "$id $option" },
		onSlide = { id, position ->
			events += "$id $position"
			replaceRow(SettingsFixtures.posterSize(position))
		},
		onAction = { events += it },
		onTheme = { events += if (it) "light" else "dark" },
		onAccent = { events += it.name },
		onReset = { events += "reset $it" },
		onUpdate = { events += it.name },
		onNotice = { events += "notice $it" },
	)

	private fun show(
		initial: SettingsState = SettingsFixtures.state(),
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
	) {
		state = initial
		showInShell(RailDestination.Settings, appearance = appearance, direction = direction) { SettingsScreen(state, actions) }
		events.clear()
	}

	/** Shows [pane] as [section] and moves into it. */
	private fun open(section: SettingsSectionId, pane: SettingsPane) {
		show(SettingsFixtures.state(section to pane, initial = section))
		right()
	}

	/** Holds a key as a remote does: one press followed by twenty repeats. */
	private fun hold(keyCode: Int) {
		val start = SystemClock.uptimeMillis()
		repeat(21) { count ->
			val event = KeyEvent(start, start + 400 + count * 100L, KeyEvent.ACTION_DOWN, keyCode, count)
			compose.runOnUiThread { compose.activity.window.decorView.dispatchKeyEvent(event) }
			compose.waitForIdle()
		}
		settle()
	}

	private fun replaceRow(row: SettingsRow) = replacePane(Appearance) { pane ->
		pane.copy(groups = pane.groups.map { group -> group.copy(blocks = group.blocks.map { if (it.id == row.id) row else it }) })
	}

	private fun replacePane(id: SettingsSectionId, change: (SettingsPane) -> SettingsPane) {
		state = state.copy(sections = state.sections.map { if (it.id == id) it.copy(pane = change(it.pane)) else it })
	}

	@Test
	fun appearanceMatchesTheDesign() {
		show()
		assertFocused("sections:Appearance")
		capture("34-settings")
	}

	@Test
	fun advancedMatchesTheDesign() {
		show(SettingsFixtures.state(initial = Advanced))
		assertFocused("sections:Advanced")
		capture("35-settings-advanced")
	}

	@Test
	fun updateMatchesTheDesign() {
		show(SettingsFixtures.state(initial = Update))
		assertFocused("sections:Update")
		capture("36-settings-update")
	}

	@Test
	fun theListSwitchesThePaneAndEndsAtItsEdges() {
		show()
		up()
		assertFocused("sections:Appearance")
		down(3)
		assertFocused("sections:Subtitles")
		assertEquals("section Subtitles", events.last())
		compose.onNodeWithText("Preferred language").assertExists()
		down(9)
		assertFocused("sections:About")
		left()
		assertFocused("rail:Settings")
		right()
		assertFocused("sections:About")
	}

	@Test
	fun backLeavesThePaneAndThenTheList() {
		show()
		select()
		assertFocused("pane:theme-dark")
		down(2)
		assertFocused("pane:ambient")
		assertTrue(back())
		assertFocused("sections:Appearance")
		right()
		assertFocused("pane:theme-dark")
		back()
		back()
		assertFocused("rail:Settings")
	}

	@Test
	fun stripsAreEnteredOnTheirSelection() {
		show()
		right(2)
		assertFocused("pane:theme-light")
		capture("34-settings-theme")
		down()
		assertFocused("pane:accent-Aurora")
		right(5)
		assertFocused("pane:accent-White")
		capture("34-settings-accent")
		right()
		assertFocused("pane:accent-White")
		select()
		up()
		assertFocused("pane:theme-dark")
		left()
		assertFocused("sections:Appearance")
		assertEquals(listOf("White"), events)
	}

	@Test
	fun leftAndRightChangeAValueUntilItsScaleEnds() {
		show()
		right()
		down(5)
		assertFocused("pane:poster-size")
		down()
		assertFocused("pane:poster-size")
		right()
		capture("34-settings-slider")
		right(5)
		assertEquals("poster-size 7", events.last())
		assertFocused("pane:poster-size")
		press(Key.Menu)
		assertEquals("reset poster-size", events.last())
		left(7)
		assertEquals("poster-size 0", events.last())
		left()
		assertFocused("sections:Appearance")
	}

	@Test
	fun aHeldKeyStopsAtTheEndOfTheScale() {
		show()
		right()
		down(5)
		hold(KeyEvent.KEYCODE_DPAD_RIGHT)
		assertEquals("poster-size 7", events.last())
		assertFocused("pane:poster-size")
		hold(KeyEvent.KEYCODE_DPAD_LEFT)
		assertEquals("poster-size 0", events.last())
		assertFocused("pane:poster-size")
	}

	@Test
	fun columnsConnectAtTheNearestRow() {
		show(SettingsFixtures.state(initial = Advanced))
		right()
		assertFocused("pane:decoding")
		down()
		right()
		assertFocused("pane:logging")
		down(3)
		assertFocused("pane:reset")
		left()
		assertFocused("pane:cache")
		up()
		capture("35-settings-value")
		down(2)
		assertFocused("pane:timeout")
		up(9)
		assertFocused("pane:decoding")
		select()
		assertFocused("list:Auto")
	}

	@Test
	fun aChoiceOpensItsListOnTheCurrentValue() {
		open(Subtitles, SettingsFixtures.subtitles)
		capture("settings-subtitles")
		down(4)
		assertFocused("pane:language")
		capture("settings-subtitles-end")
		down()
		assertFocused("pane:language")
		select()
		assertFocused("list:Portuguese")
		capture("settings-choice")
		down()
		select()
		assertFocused("pane:language")
		assertEquals(listOf("language Romanian"), events)
		select()
		back()
		assertFocused("pane:language")
	}

	@Test
	fun destructiveActionsAskFirst() {
		show(SettingsFixtures.state(initial = Advanced))
		right()
		down()
		right()
		down(2)
		select()
		assertFocused("buttons:cancel")
		capture("settings-confirm")
		select()
		assertFocused("pane:reset")
		assertEquals(emptyList<String>(), events)
		select()
		right()
		select()
		assertEquals(listOf("reset"), events)
		assertFocused("pane:reset")
	}

	@Test
	fun theUpdateCardFollowsTheUpdate() {
		open(Update, SettingsFixtures.update(SettingsFixtures.available))
		assertFocused("pane:update")
		capture("36-settings-update-focused")
		left()
		assertFocused("pane:update-Skip")
		right()
		select()
		assertEquals(listOf("Download"), events)

		val facts = listOf("17.4 of 38.6 MB")
		replacePane(Update) { SettingsFixtures.update(UpdateStatus.Downloading("2.5.0", .45f, facts)) }
		settle()
		assertFocused("pane:update")
		capture("36-settings-update-downloading")

		replacePane(Update) { SettingsFixtures.update(UpdateStatus.Installing("2.5.0")) }
		settle()
		assertFocused("pane:automatic")
		capture("36-settings-update-installing")
		up()
		assertFocused("pane:automatic")

		replacePane(Update) { SettingsFixtures.update(UpdateStatus.Ready("2.5.0", listOf("38.6 MB"))) }
		settle()
		assertFocused("pane:automatic")
		up()
		assertFocused("pane:update")
		capture("36-settings-update-ready")
	}

	@Test
	fun updateStatesWithoutANewVersion() {
		open(Update, SettingsFixtures.update(UpdateStatus.Checking(listOf("Installed 2.4.1 (2411)"))))
		assertFocused("pane:automatic")
		capture("36-settings-update-checking")

		replacePane(Update) { SettingsFixtures.update(UpdateStatus.UpToDate("2.4.1", listOf("Stable channel", "Checked 14:32"))) }
		settle()
		up()
		assertFocused("pane:update")
		capture("36-settings-update-current")

		val message = "The download stopped because the connection was lost. Check the network of your TV and try again."
		replacePane(Update) { SettingsFixtures.update(UpdateStatus.Failed(message)) }
		settle()
		assertFocused("pane:update")
		capture("36-settings-update-failed")
	}

	@Test
	fun aBuildWithoutUpdatesSaysSoAndHasNothingToFocus() {
		open(Update, SettingsFixtures.manualUpdate)
		assertFocused("sections:Update")
		capture("36-settings-update-manual")
	}

	@Test
	fun longReleaseNotesCanBeScrolled() {
		val changes = List(14) {
			val text = "Change number ${it + 1} with a description that needs more room than a single line of this card has to offer"
			SettingsChange(ChangeKind.entries[it % 3], text)
		}
		open(Update, SettingsFixtures.update(SettingsFixtures.available, changes))
		down()
		assertFocused("pane:automatic")
		down(2)
		left()
		down(20)
		capture("36-settings-update-notes")
		compose.onNodeWithText("Change number 14", substring = true).assertExists()
		up(20)
		assertFocused("pane:update")
	}

	@Test
	fun loadingAndFailedPanesKeepFocusReachable() {
		val offline = Notice(NoticeKind.Offline, "The server can't be reached", "Values on the server are not shown.", "Try again")
		show(SettingsFixtures.state(Requests to SettingsPane(notice = offline), Server to SettingsFixtures.server.copy(notice = offline)))
		down()
		right()
		assertFocused("sections:HomeScreen")
		capture("settings-loading")
		down(3)
		right()
		assertFocused("pane:action")
		capture("settings-notice")
		select()
		assertEquals("notice Requests", events.last())
		back()
		assertFocused("sections:Requests")
		right()
		left()
		assertFocused("sections:Requests")
		down()
		right()
		assertFocused("pane:notice")
		capture("settings-notice-banner")
		down()
		assertFocused("pane:switch")
	}

	@Test
	fun contentThatGoesAwayGivesFocusBackToTheList() {
		open(Server, SettingsFixtures.server)
		assertFocused("pane:switch")
		replacePane(Server) { SettingsPane(isLoading = true) }
		settle()
		assertFocused("sections:Server")
	}

	@Test
	fun longTextIsCutOffAndDisabledRowsAreSkipped() {
		val long = "An unusually long value that nobody expected to see in this place on the screen"
		val options = listOf(SettingsOption("x", long))
		val pane = SettingsPane(
			groups = listOf(
				SettingsGroup(
					"Long",
					listOf(
						ChoiceRow("a", "Title that also has a lot to say about what it does", options, "x", detail = "$long $long"),
						ChoiceRow("b", "Not known yet", emptyList(), selected = null, enabled = false),
						SliderRow("c", "Disabled slider", 2, 5, value = "Medium", enabled = false),
						UsageRow("d", "Empty cache", 0f, "0 MB", "Clear", enabled = false),
						ActionRow("e", "Open", long),
					),
				),
			),
			end = listOf(
				SettingsFixtures.facts("Facts", "A label that is long" to long, "Short" to "1"),
				SettingsGroup(null, listOf(ChoiceRow("g", "Narrow row with a title", options, "x", detail = long))),
			),
		)
		open(HomeScreen, pane)
		assertFocused("pane:a")
		capture("settings-long-text")
		down()
		assertFocused("pane:e")
	}

	@Test
	fun lightTheme() {
		val light = SettingsFixtures.appearance.copy(
			groups = listOf(
				SettingsGroup("Theme", listOf(ThemeBlock("theme", isLight = true))),
				SettingsGroup("Accent", listOf(AccentBlock("accent", CrackflixAccent.Green))),
			) + SettingsFixtures.appearance.groups.drop(2),
		)
		show(SettingsFixtures.state(Appearance to light), CrackflixAppearance(light = true, accent = CrackflixAccent.Green))
		capture("34-settings-light")
		down(6)
		right()
		down()
		capture("35-settings-advanced-light")
		back()
		down()
		right()
		capture("36-settings-update-light")
	}

	@Test
	fun rightToLeft() {
		show(SettingsFixtures.state(initial = Advanced), direction = LayoutDirection.Rtl)
		left()
		assertFocused("pane:decoding")
		left()
		capture("35-settings-advanced-rtl")
		assertEquals("decoding On", events.last())
		down()
		left()
		assertFocused("pane:logging")
		right(2)
		assertFocused("sections:Advanced")
		right()
		assertFocused("rail:Settings")
	}

	@Test
	fun aboutListsFactsAcrossTheFullWidth() {
		show(SettingsFixtures.state(initial = About))
		capture("settings-about")
	}
}
