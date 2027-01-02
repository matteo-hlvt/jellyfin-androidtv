package app.crackflix.tv.ui.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.player.PlayerFixtures.Duration
import app.crackflix.tv.ui.player.PlayerFixtures.Position
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import app.crackflix.tv.ui.theme.CrackflixPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerOverlayTest : ScreenTest() {
	private var state by mutableStateOf(PlayerFixtures.state)
	private val events = mutableListOf<String>()
	private val controller = PlayerController()
	private val timeline = PlayerTimeline({ Position }, { Duration }, { Duration * 78 / 100 }, thumbnail = { null })
	private val actions = PlayerActions(
		onPlay = { events += "play" },
		onPause = { events += "pause" },
		onSeek = { events += "seek ${formatTime(it)}" },
		onLeave = { events += "leave" },
		onSkip = { events += "skip ${it.id}" },
		onPlayNext = { events += "play next" },
		onDismissUpNext = { events += "dismiss next" },
		onOpenChoices = { events += "open $it" },
		onCloseChoices = { events += "close $it" },
		onChoose = { setting, option -> events += "choose $setting $option" },
		onStep = { setting, step -> events += "step $setting $step" },
		onReset = { events += "reset $it" },
		onToggle = { setting, checked -> events += "toggle $setting $checked" },
		onRetry = { events += "retry" },
		onRestart = { events += "restart" },
		onContinue = { events += "continue" },
		onStop = { events += "stop" },
	)

	private fun showWith(timeline: PlayerTimeline) = show(timeline = timeline)

	private fun show(
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
		timeline: PlayerTimeline = this.timeline,
	) = showInWindow(appearance, direction) { FakeVideo { PlayerOverlay(state, timeline, actions, controller = controller) } }

	@Test
	fun matchesTheDesignWithSettings() {
		state = state.copy(stats = PlayerFixtures.stats, settings = PlayerFixtures.withStats, upNext = PlayerFixtures.upNext)
		show()
		assertFocused("prompt:action")
		press(Key.DirectionUp)
		assertFocused("transport:play")
		right(6)
		assertFocused("tools:Settings")
		select()
		assertFocused("settings:Subtitles")
		capture("21-player-options")
	}

	@Test
	fun matchesTheDesignWithSkipIntro() {
		state = state.copy(segment = PlayerFixtures.intro)
		show()
		assertFocused("prompt:action")
		press(Key.DirectionUp)
		press(Key.MediaFastForward)
		assertFocused("transport:play")
		capture("22-player-skip-intro")
	}

	@Test
	fun controlsWalkFromTheScrubberToTheOffer() {
		show()
		assertFocused("screen:page")
		select()
		assertFocused("transport:play")
		assertEquals(emptyList<String>(), events)
		left(3)
		assertFocused("transport:previous")
		up()
		assertFocused("scrubber:thumb")
		up()
		assertFocused("scrubber:thumb")
		capture("player-scrubber")
		select()
		right()
		assertEquals(listOf("pause", "seek 30:22"), events)
		assertFocused("scrubber:thumb")
		down()
		assertFocused("transport:previous")
		right(9)
		assertFocused("tools:Settings")
		state = state.copy(segment = PlayerFixtures.intro)
		settle()
		assertFocused("prompt:action")
		left()
		assertFocused("tools:Settings")
		right()
		assertFocused("prompt:action")
	}

	@Test
	fun controlsStartOnPlayAndHideByThemselves() {
		show()
		down()
		right(3)
		back()
		assertFocused("screen:page")
		select()
		assertFocused("transport:play")
		settle(6_000)
		assertFocused("screen:page")
		state = state.copy(isPaused = true)
		settle(20_000)
		assertFocused("transport:play")
		back()
		capture("player-paused")
		assertTrue(back())
		assertEquals(listOf("leave"), events)
	}

	@Test
	fun unavailableCommandsAreSkipped() {
		state = PlayerState(title = "Home video", canSeek = false)
		showWith(PlayerTimeline({ 95 * 60_000L }, { null }))
		select()
		left()
		right()
		up()
		assertFocused("transport:play")
		capture("player-minimal")
	}

	@Test
	fun seekingWithoutControlsShowsOnlyTheScrubber() {
		showWith(PlayerTimeline({ Position }, { 2 * Duration }))
		assertFocused("screen:page")
		right(2)
		capture("player-seek")
		assertEquals("seek 30:32", events.last())
		assertFocused("screen:page")
	}

	@Test
	fun thumbnailsShowTheirPartOfTheSheet() {
		val sheet = ImageBitmap(200, 42)
		Canvas(sheet).drawRect(100f, 0f, 200f, 42f, Paint().apply { color = CrackflixPalette.Violet })
		val thumbnail = SeekThumbnail(sheet, IntOffset(100, 0), IntSize(100, 42))
		showWith(PlayerTimeline({ Duration - 5_000 }, { Duration }, thumbnail = { thumbnail }))
		press(Key.MediaFastForward)
		capture("player-seek-thumbnail")
		assertEquals(listOf("seek 47:59"), events)
	}

	@Test
	fun longTitlesAreCutShort() {
		val title = "The Extraordinarily Long and Winding Chronicle of the Lighthouse Keeper's Seven Forgotten Daughters"
		state = state.copy(title = title, subtitle = "S04 E09 · $title", upNext = PlayerFixtures.upNext.copy(title = title))
		show()
		up()
		press(Key.Captions)
		capture("player-long")
		back()
		state = state.copy(status = PlayerStatus.Loading)
		settle()
		capture("player-long-loading")
	}

	@OptIn(ExperimentalTestApi::class)
	@Test
	fun anOfferDoesNotInterruptASeekOnTheScrubber() {
		show()
		select()
		up()
		compose.onRoot().performKeyInput { keyDown(Key.DirectionRight) }
		state = state.copy(segment = PlayerFixtures.intro)
		settle(300)
		assertFocused("scrubber:thumb")
		compose.onRoot().performKeyInput { keyUp(Key.DirectionRight) }
		settle()
		assertFocused("scrubber:thumb")
		assertEquals(1, events.size)
	}

	@Test
	fun skipTakesFocusUntilItsPartIsOver() {
		state = state.copy(segment = PlayerFixtures.intro)
		show()
		assertFocused("prompt:action")
		capture("player-skip-only")
		select()
		assertEquals(listOf("skip intro"), events)
		down()
		assertFocused("screen:page")
		state = state.copy(segment = PlayerSegment("recap", SegmentKind.Recap))
		settle()
		assertFocused("prompt:action")
		state = state.copy(segment = null)
		settle()
		assertFocused("screen:page")
	}

	@Test
	fun upNextCanBeDismissedWithAndWithoutControls() {
		state = state.copy(upNext = PlayerFixtures.upNext)
		showWith(PlayerTimeline({ Position }, { Duration }, upNextIn = { 12 }))
		assertFocused("prompt:action")
		capture("player-up-next")
		up()
		assertFocused("transport:play")
		back()
		assertFocused("prompt:action")
		select()
		back()
		assertFocused("screen:page")
		assertEquals(listOf("play next", "dismiss next"), events)
	}

	@Test
	fun panelsRememberTheirRowAndGiveFocusBack() {
		show()
		select()
		right(6)
		select()
		down()
		assertFocused("settings:Audio")
		select()
		assertFocused("choices:atmos")
		capture("player-audio")
		down()
		select()
		assertFocused("settings:Audio")
		assertEquals(listOf("open Audio", "choose Audio commentary", "close Audio"), events)
		back()
		assertFocused("tools:Settings")
		select()
		assertFocused("settings:Subtitles")
		settle(20_000)
		assertFocused("settings:Subtitles")
	}

	@Test
	fun everySettingFitsAndCanBeChanged() {
		state = state.copy(settings = PlayerFixtures.allSettings, segment = PlayerFixtures.intro)
		show()
		press(Key.Menu)
		assertFocused("settings:Subtitles")
		down(5)
		assertFocused("settings:SubtitleDelay")
		right()
		left()
		select()
		down()
		left()
		assertEquals(listOf("step SubtitleDelay 1", "step SubtitleDelay -1", "reset SubtitleDelay"), events)
		capture("player-settings-steppers")
		down(2)
		select()
		assertEquals("toggle Stats true", events.last())
		down(3)
		assertFocused("settings:Chapters")
		capture("player-settings-end")
	}

	@Test
	fun longListsOpenAtTheirSelection() {
		show()
		controller.openChoices(PlayerSetting.Chapters)
		settle()
		assertFocused("choices:chapter-16")
		capture("player-chapters")
		select()
		assertFocused("screen:page")
	}

	@Test
	fun choicesLoadFailAndRecover() {
		fun download(choices: SettingControl.Choices) {
			state = state.copy(settings = listOf(PlayerSettingRow(PlayerSetting.SubtitleDownload, choices)))
			settle()
		}
		download(SettingControl.Choices(isLoading = true))
		show()
		controller.openSettings()
		settle()
		select()
		capture("player-choices-loading")
		download(SettingControl.Choices(notice = Notice(NoticeKind.Error, "Couldn't search", "The server did not answer.", "Try again")))
		assertFocused("choices:retry")
		capture("player-choices-error")
		select()
		assertEquals(listOf("open SubtitleDownload", "open SubtitleDownload"), events)
		download(PlayerFixtures.subtitles)
		assertFocused("choices:en-sdh")
		download(SettingControl.Choices())
		capture("player-choices-empty")
		back()
		assertFocused("settings:SubtitleDownload")
	}

	@Test
	fun theListOfDownloadsStaysOpenForTheResult() {
		fun download(choices: SettingControl.Choices) {
			state = state.copy(settings = listOf(PlayerSettingRow(PlayerSetting.SubtitleDownload, choices)))
			settle()
		}
		download(PlayerFixtures.subtitles)
		show()
		controller.openSettings()
		settle()
		select()
		select()
		download(SettingControl.Choices(isLoading = true))
		download(SettingControl.Choices(notice = Notice(NoticeKind.Error, "Not added", "The server did not answer.", "Try again")))
		assertFocused("choices:retry")
		back()
		assertFocused("settings:SubtitleDownload")
		assertEquals(listOf("open SubtitleDownload", "choose SubtitleDownload en-sdh", "close SubtitleDownload"), events)

		select()
		state = state.copy(status = PlayerStatus.Loading)
		settle()
		assertEquals(listOf("open SubtitleDownload", "close SubtitleDownload"), events.takeLast(2))
		assertTrue(!controller.isPanelOpen)
	}

	@Test
	fun loadingLeadsToPlayback() {
		state = state.copy(status = PlayerStatus.Loading, backdrop = Art(seed = "Drift", hue = 205))
		show()
		settle(700)
		capture("player-loading")
		select()
		state = state.copy(status = PlayerStatus.Buffering)
		settle()
		assertFocused("screen:page")
		capture("player-buffering")
	}

	@Test
	fun failureOffersRetryAndBack() {
		state = state.copy(failure = Notice(NoticeKind.Error, "Couldn't play this video", "The server stopped sending data.", "Try again"))
		show()
		assertFocused("screen:retry")
		capture("player-error")
		select()
		right()
		select()
		assertEquals(listOf("retry", "leave"), events)
	}

	@Test
	fun theNextEpisodeCanDoWithoutPictureAndSummary() {
		state = state.copy(upNext = PlayerFixtures.upNext.copy(art = null, overview = null))
		showWith(PlayerTimeline({ Position }, { Duration }, upNextIn = { 12 }))
		assertFocused("prompt:action")
		capture("player-up-next-short")
		state = state.copy(status = PlayerStatus.Ended)
		settle()
		assertFocused("screen:next")
		capture("player-end-next-short")
	}

	@Test
	fun theEndOffersTheNextEpisode() {
		state = state.copy(status = PlayerStatus.Ended, upNext = PlayerFixtures.upNext)
		showWith(PlayerTimeline({ Duration }, { Duration }, upNextIn = { 9 }))
		assertFocused("screen:next")
		capture("player-end-next")
		select()
		state = state.copy(upNext = null)
		settle()
		assertFocused("screen:restart")
		capture("player-end")
		select()
		back()
		assertEquals(listOf("play next", "restart", "leave"), events)
	}

	@Test
	fun askingToContinueKeepsTheDarkLook() {
		state = state.copy(isPaused = true, isAskingToContinue = true)
		show(CrackflixAppearance(light = true))
		assertFocused("answers:continue")
		capture("player-still-watching")
		press(Key.MediaPlay)
		right()
		select()
		assertEquals(listOf("continue", "stop"), events)
	}

	@Test
	fun mirrorsInRightToLeftLayouts() {
		state = state.copy(segment = PlayerFixtures.intro, chapterMarks = List(6) { it * 8 * PlayerFixtures.Minute })
		show(direction = LayoutDirection.Rtl)
		up(2)
		press(Key.DirectionLeft)
		assertEquals(listOf("seek 30:22"), events)
		capture("player-rtl")
	}
}
