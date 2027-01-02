package app.crackflix.tv.ui.player

import android.view.KeyEvent.ACTION_DOWN
import android.view.KeyEvent.ACTION_UP
import android.view.KeyEvent.FLAG_CANCELED
import android.view.KeyEvent.KEYCODE_CAPTIONS
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_INFO
import android.view.KeyEvent.KEYCODE_MEDIA_FAST_FORWARD
import android.view.KeyEvent.KEYCODE_MEDIA_NEXT
import android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
import android.view.KeyEvent.KEYCODE_MEDIA_REWIND
import android.view.KeyEvent.KEYCODE_MEDIA_STOP
import android.view.KeyEvent.KEYCODE_VOLUME_UP
import androidx.compose.ui.input.key.KeyEvent
import app.crackflix.tv.ui.player.PlayerFixtures.Minute
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import android.view.KeyEvent as AndroidKeyEvent

@RunWith(RobolectricTestRunner::class)
class PlayerControllerTest {
	private val events = mutableListOf<String>()
	private var position = 10 * Minute
	private var duration: Long? = 45 * Minute
	private val controller = PlayerController().apply {
		timeline = PlayerTimeline({ position }, { duration })
		actions = PlayerActions(
			onPlay = { events += "play" },
			onPause = { events += "pause" },
			onSeek = { events += "seek ${formatTime(it)}" },
			onPrevious = { events += "previous" },
			onNext = { events += "next" },
			onStop = { events += "stop" },
			onLeave = { events += "leave" },
			onPlayNext = { events += "play next" },
			onDismissUpNext = { events += "dismiss next" },
			onOpenChoices = { events += "open $it" },
			onRetry = { events += "retry" },
			onContinue = { events += "continue" },
		)
	}

	init {
		update(PlayerFixtures.state)
	}

	private fun update(state: PlayerState) {
		controller.state = state
		controller.onStateChanged()
	}

	private fun send(action: Int, code: Int, repeat: Int = 0, flags: Int = 0) =
		controller.onKeyEvent(KeyEvent(AndroidKeyEvent(0, 0, action, code, repeat, 0, 0, 0, flags)))

	private fun press(code: Int): Boolean = send(ACTION_DOWN, code).also { assertEquals(it, send(ACTION_UP, code)) }

	@Test
	fun aTapSeeksOnceWhenTheKeyIsReleased() {
		assertTrue(send(ACTION_DOWN, KEYCODE_DPAD_RIGHT))
		assertEquals(emptyList<String>(), events)
		assertTrue(send(ACTION_UP, KEYCODE_DPAD_RIGHT))
		press(KEYCODE_DPAD_LEFT)
		assertEquals(listOf("seek 10:10", "seek 10:00"), events)
		assertFalse(controller.isVisible)
	}

	@Test
	fun tapsAddUpWhilePlaybackCatchesUp() {
		repeat(3) { press(KEYCODE_DPAD_RIGHT) }
		assertEquals("seek 10:30", events.last())
		controller.finishSeek()
		position = 20 * Minute
		press(KEYCODE_DPAD_RIGHT)
		assertEquals("seek 20:10", events.last())
	}

	@Test
	fun aHeldKeyAcceleratesAndStaysWithinTheVideo() {
		send(ACTION_DOWN, KEYCODE_DPAD_RIGHT)
		val steps = (1..60).map { repeat ->
			val before = controller.seekTarget!!
			send(ACTION_DOWN, KEYCODE_DPAD_RIGHT, repeat)
			controller.seekTarget!! - before
		}
		assertEquals(steps.sorted(), steps)
		assertTrue(steps.last() > steps.first())
		repeat(400) { send(ACTION_DOWN, KEYCODE_DPAD_RIGHT, 61 + it) }
		send(ACTION_UP, KEYCODE_DPAD_RIGHT)
		assertEquals(listOf("seek 44:59"), events)

		send(ACTION_DOWN, KEYCODE_DPAD_LEFT)
		repeat(1_000) { send(ACTION_DOWN, KEYCODE_DPAD_LEFT, 1 + it) }
		send(ACTION_UP, KEYCODE_DPAD_LEFT)
		assertEquals("seek 0:00", events.last())
	}

	@Test
	fun longerTitlesReachAHigherPace() {
		fun crossing(minutes: Int): Int {
			var left = minutes * Minute
			var repeats = 0
			while (left > 0) left -= heldSeekStep(++repeats, minutes * Minute)
			return repeats
		}
		// Televisions repeat a held key about twenty times a second.
		assertTrue("episode: ${crossing(45)}", crossing(45) in 200..500)
		assertTrue("film: ${crossing(180)}", crossing(180) in 200..500)
	}

	@Test
	fun aCancelledOrInterruptedSeekIsDropped() {
		send(ACTION_DOWN, KEYCODE_DPAD_RIGHT)
		send(ACTION_UP, KEYCODE_DPAD_RIGHT, flags = FLAG_CANCELED)
		send(ACTION_DOWN, KEYCODE_DPAD_RIGHT)
		controller.onBack(isPromptFocused = false)
		send(ACTION_UP, KEYCODE_DPAD_RIGHT)
		assertEquals(emptyList<String>(), events)
		assertNull(controller.seekTarget)
	}

	@Test
	fun directionsAreMirroredInRightToLeftLayouts() {
		controller.isRtl = true
		press(KEYCODE_DPAD_LEFT)
		assertEquals(listOf("seek 10:10"), events)
	}

	@Test
	fun otherKeysShowTheControlsAndThenBelongToThem() {
		listOf(KEYCODE_DPAD_UP, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER, KEYCODE_INFO).forEach { key ->
			assertTrue(press(key))
			assertTrue(controller.isVisible)
			controller.hide()
		}
		controller.show()
		listOf(KEYCODE_DPAD_UP, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER).forEach { assertFalse(press(it)) }
		assertFalse(press(KEYCODE_VOLUME_UP))
		assertEquals(emptyList<String>(), events)
	}

	@Test
	fun directionsShowTheControlsWhenTheVideoCannotSeek() {
		update(PlayerFixtures.state.copy(canSeek = false))
		press(KEYCODE_DPAD_RIGHT)
		assertTrue(controller.isVisible)
		press(KEYCODE_MEDIA_FAST_FORWARD)
		assertEquals(emptyList<String>(), events)
	}

	@Test
	fun mediaKeysActOncePerPressInEveryState() {
		send(ACTION_DOWN, KEYCODE_MEDIA_PLAY_PAUSE)
		assertTrue(send(ACTION_DOWN, KEYCODE_MEDIA_PLAY_PAUSE, repeat = 1))
		assertTrue(send(ACTION_UP, KEYCODE_MEDIA_PLAY_PAUSE))
		press(KEYCODE_MEDIA_PLAY)
		controller.openSettings()
		press(KEYCODE_MEDIA_PAUSE)
		press(KEYCODE_MEDIA_NEXT)
		press(KEYCODE_MEDIA_PREVIOUS)
		press(KEYCODE_MEDIA_FAST_FORWARD)
		press(KEYCODE_MEDIA_REWIND)
		press(KEYCODE_MEDIA_STOP)
		assertEquals(listOf("pause", "pause", "next", "previous", "seek 10:10", "seek 10:00", "stop"), events)

		events.clear()
		update(PlayerFixtures.state.copy(isPaused = true, hasNext = false, hasPrevious = false))
		listOf(KEYCODE_MEDIA_PAUSE, KEYCODE_MEDIA_NEXT, KEYCODE_MEDIA_PREVIOUS).forEach { assertTrue(press(it)) }
		press(KEYCODE_MEDIA_PLAY)
		assertEquals(listOf("play"), events)
	}

	@Test
	fun playContinuesFromEveryInterruption() {
		update(PlayerFixtures.state.copy(status = PlayerStatus.Ended, upNext = PlayerFixtures.upNext))
		press(KEYCODE_MEDIA_PLAY)
		update(PlayerFixtures.state.copy(isAskingToContinue = true))
		press(KEYCODE_MEDIA_PLAY_PAUSE)
		assertEquals(listOf("play next", "continue"), events)
	}

	@Test
	fun trackKeysOpenAndCloseTheirList() {
		press(KEYCODE_CAPTIONS)
		assertEquals(PlayerSetting.Subtitles, controller.openChoices)
		assertFalse(press(KEYCODE_DPAD_CENTER))
		press(KEYCODE_CAPTIONS)
		assertFalse(controller.isPanelOpen)
		update(PlayerFixtures.state.copy(settings = emptyList()))
		press(KEYCODE_CAPTIONS)
		assertFalse(controller.isPanelOpen)
		assertEquals(listOf("open Subtitles"), events)
	}

	@Test
	fun aPanelClosesWhenItsSettingDisappears() {
		press(KEYCODE_CAPTIONS)
		update(PlayerFixtures.state.copy(settings = PlayerFixtures.settings.drop(1)))
		assertFalse(controller.isPanelOpen)
	}

	@Test
	fun backUndoesOneThingAtATime() {
		update(PlayerFixtures.state.copy(segment = PlayerFixtures.intro))
		controller.show()
		controller.openSettings()
		controller.openChoices(PlayerSetting.Audio)
		fun back() = controller.onBack(isPromptFocused = false)
		back()
		assertNull(controller.openChoices)
		assertTrue(controller.isPanelOpen)
		back()
		assertFalse(controller.isPanelOpen)
		back()
		assertFalse(controller.isVisible)
		back()
		assertNull(controller.prompt)
		assertFalse("leave" in events)
		back()
		assertEquals("leave", events.last())
	}

	@Test
	fun aDismissedOfferReturnsOnlyWithTheNextOne() {
		val offering = PlayerFixtures.state.copy(upNext = PlayerFixtures.upNext)
		update(offering)
		assertTrue(press(KEYCODE_DPAD_DOWN))
		update(offering.copy(isPaused = true))
		assertNull(controller.prompt)
		assertEquals(listOf("dismiss next"), events)
		update(PlayerFixtures.state)
		update(offering)
		assertEquals(PlayerPrompt.Next(PlayerFixtures.upNext), controller.prompt)
	}
}
