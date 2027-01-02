package app.crackflix.tv.app

import android.media.AudioManager
import android.media.AudioManager.OnAudioFocusChangeListener
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_LEFT
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_DPAD_UP
import android.view.KeyEvent.KEYCODE_MEDIA_AUDIO_TRACK
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import android.view.KeyEvent.KEYCODE_MENU
import android.view.View
import android.view.ViewGroup
import androidx.core.content.getSystemService
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.item
import app.crackflix.tv.player.PlayerFragment
import app.crackflix.tv.userData
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.extensions.ticks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.Shadows.shadowOf
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PlayerFlowTest : PlayerTest() {
	private val movie = jellyfin.library.movies.first()

	private fun streamRequests() = jellyfin.requests.count { "/PlaybackInfo" in it }

	@Test
	fun backFromContinueWatchingLeavesTheRowReadyForTheNextPress() {
		val next = jellyfin.library.movies[1]
		jellyfin.resume = listOf(movie.id, next.id)
		jellyfin.watched[jellyfin.userA.id to movie.id] = userData(position = 30 * TicksPerMinute)
		openApp()
		waitForFocus("row-resume:${movie.id}")
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(movie)
		press(KEYCODE_BACK)
		waitForText("Continue watching")
		waitForFocus("row-resume:${movie.id}")
		// During the fade the outgoing view can still hold Android focus after the page is composed.
		lateinit var outgoing: View
		onActivity { activity ->
			outgoing = View(activity).apply { isFocusableInTouchMode = true }
			activity.addContentView(outgoing, ViewGroup.LayoutParams(100, 100))
			assertTrue(outgoing.requestFocus())
		}
		settle()
		onActivity {
			assertTrue(outgoing.hasFocus())
			(outgoing.parent as ViewGroup).removeView(outgoing)
		}
		settle()
		assertEquals("row-resume:${movie.id}", focused)
		press(KEYCODE_DPAD_RIGHT)
		assertEquals("row-resume:${next.id}", focused)
	}

	@Test
	fun aMovieResumesAndIsLeftWhereItIs() {
		jellyfin.watched[jellyfin.userA.id to movie.id] = userData(position = 30 * TicksPerMinute)
		val stream = CountDownLatch(1)
		jellyfin.beforeAnswer = { if ("/Videos/" in it) stream.await() }
		play(movie)
		waitForText("Loading")
		capture("app-player-loading")
		stream.countDown()
		waitForPicture(movie)
		assertTrue("$position", position in 30.minutes..31.minutes)

		press(KEYCODE_DPAD_CENTER)
		assertEquals("transport:play", focused)
		capture("app-player-controls")
		press(KEYCODE_DPAD_CENTER)
		assertTrue(controller!!.isPaused)
		press(KEYCODE_BACK)
		capture("app-player-paused")
		press(KEYCODE_MEDIA_PLAY_PAUSE)
		assertFalse(controller!!.isPaused)

		// The controls are gone, so a direction seeks.
		press(KEYCODE_DPAD_RIGHT)
		waitForPosition(30.minutes + 30.seconds)
		press(KEYCODE_BACK)
		waitForText("Recently added Movies")
		val (stop) = jellyfin.stops
		assertEquals(movie.id, stop.itemId)
		assertTrue("${stop.positionTicks?.ticks}", stop.positionTicks!!.ticks in 30.minutes + 30.seconds..32.minutes)
		assertFalse("The server has to remember that", stop.failed)
		assertFalse(koin<NavigationRepository>().canGoBack)
	}

	@Test
	fun theScrubberShowsWhereItGoes() {
		play(movie, from = 10.minutes)
		waitForPicture(movie)
		press(KEYCODE_DPAD_UP, KEYCODE_DPAD_UP)
		assertEquals("scrubber:thumb", focused)
		repeat(4) { press(KEYCODE_DPAD_RIGHT) }
		waitForPosition(12.minutes)
		waitFor("the pictures") { jellyfin.hasSentThumbnails }
		longPress(KEYCODE_DPAD_RIGHT) { capture("app-player-scrubber") }
		press(KEYCODE_DPAD_DOWN)
		assertEquals("transport:play", focused)
	}

	@Test
	fun theSettingsChangeWhatPlays() {
		play(movie, from = 10.minutes)
		waitForPicture(movie)
		press(KEYCODE_MENU)
		waitForFocus("settings:Subtitles")
		capture("app-player-settings")

		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		capture("app-player-quality")
		assertEquals(1, streamRequests())
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		waitFor("another stream") { streamRequests() == 2 }
		assertEquals("10", preferences[UserPreferences.maxBitrate])
		waitForPicture(movie)
		assertTrue("$position", position in 10.minutes..12.minutes)

		press(KEYCODE_MENU)
		waitForFocus("settings:Subtitles")
		repeat(5) { press(KEYCODE_DPAD_DOWN) }
		assertEquals("settings:Stats", focused)
		press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN)
		assertEquals("settings:Chapters", focused)
		settle(1_500)
		capture("app-player-stats")
		press(KEYCODE_DPAD_CENTER)
		capture("app-player-chapters")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		waitForPosition(movie.length / 5)
	}

	@Test
	fun theOriginalQualityReturnsToTheLimitFromBefore() {
		preferences[UserPreferences.maxBitrate] = "120"
		play(movie, from = 10.minutes)
		waitForPicture(movie)
		chooseQuality(KEYCODE_DPAD_DOWN)
		chooseQuality(KEYCODE_DPAD_DOWN)
		chooseQuality(KEYCODE_DPAD_UP, KEYCODE_DPAD_UP)
		assertEquals("120", preferences[UserPreferences.maxBitrate])
	}

	/** Goes from the quality in force to another one. */
	private fun chooseQuality(vararg moves: Int) {
		val requests = streamRequests()
		press(KEYCODE_MENU)
		waitForFocus("settings:Subtitles")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER, *moves, KEYCODE_DPAD_CENTER)
		waitFor("another stream") { streamRequests() > requests }
		waitForPicture(movie)
	}

	private fun chooseCommentary() {
		press(KEYCODE_MEDIA_AUDIO_TRACK)
		waitForFocus("choices:1")
		press(KEYCODE_DPAD_DOWN)
		assertEquals("choices:4", focused)
		press(KEYCODE_DPAD_CENTER)
	}

	@Test
	fun anotherQualityKeepsTheAudioTrack() {
		jellyfin.library.hasCommentary = true
		jellyfin.isConverting = true
		play(movie, from = 10.minutes)
		waitForPicture(movie)
		chooseCommentary()
		waitFor("the commentary") { jellyfin.audioRequests.lastOrNull() == 4 }
		waitForPicture(movie)
		chooseQuality(KEYCODE_DPAD_DOWN)
		assertEquals(4, jellyfin.audioRequests.last())
	}

	@Test
	fun anAudioTrackCanBeChosenBeforeThePictureMovesOn() {
		jellyfin.library.hasCommentary = true
		jellyfin.isConverting = true
		play(movie, from = 10.minutes)
		waitForPicture(movie)
		val stream = CountDownLatch(1)
		jellyfin.beforeAnswer = { if ("/Videos/" in it) stream.await() }
		seek(80.minutes)
		settle()
		assertFalse(controller!!.isPlaying)
		chooseCommentary()
		stream.countDown()
		waitFor("the commentary") { jellyfin.audioRequests.lastOrNull() == 4 }
		waitForPicture(movie)
		waitForPosition(80.minutes)
	}

	@Test
	fun losingTheSoundToAnotherAppIsAPause() {
		play(movie, from = 10.minutes)
		waitForPicture(movie)
		onActivity {
			val request = shadowOf(application.getSystemService<AudioManager>()).lastAudioFocusRequest.audioFocusRequest
			ReflectionHelpers.callInstanceMethod<OnAudioFocusChangeListener>(request, "getOnAudioFocusChangeListener")
				.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS)
		}
		waitForFocus("transport:play")
		assertTrue(controller!!.isPaused)
		press(KEYCODE_MEDIA_PLAY_PAUSE)
		waitForPicture(movie)
	}

	@Test
	fun aProblemIsShownUntilItIsSolved() {
		jellyfin.isPlayable = false
		play(movie, from = 10.minutes)
		waitForText("Playback failed")
		capture("app-player-failure")
		assertEquals("screen:retry", focused)
		press(KEYCODE_DPAD_CENTER)
		waitFor("another attempt") { streamRequests() == 2 }
		waitForText("Playback failed")

		jellyfin.isPlayable = true
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(movie)
		assertTrue("$position", position in 10.minutes..12.minutes)

		// The server goes away in the middle.
		jellyfin.isOffline = true
		seek(80.minutes)
		waitFor("the failure", timeout = 30_000) { focused == "screen:retry" }
		jellyfin.isOffline = false
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(movie)
		assertTrue("$position", position >= 79.minutes)
		press(KEYCODE_BACK)
		waitForText("Recently added Movies")
	}

	@Test
	fun anotherDeviceCanStopIt() {
		play(movie)
		waitForPicture(movie)
		onActivity { controller!!.endPlayback(true) }
		waitForText("Recently added Movies")
		assertEquals(1, jellyfin.stops.size)
	}

	@Test
	fun liveTelevisionKeepsItsOwnControls() {
		val channel = item(900, BaseItemKind.TV_CHANNEL, "News").copy(runTimeTicks = 60 * TicksPerMinute)
		jellyfin.library.movies += channel
		openApp()
		waitForText("Recently added Movies")
		koin<VideoQueueManager>().setCurrentVideoQueue(listOf(channel))
		onActivity { koin<NavigationRepository>().navigate(Destinations.videoPlayer(0)) }
		var controls: View? = null
		waitFor("the player") {
			onActivity { controls = it.findViewById(R.id.leanback_fragment) }
			controls != null
		}
		assertTrue(controller?.fragment is PlayerFragment)
		assertEquals(View.VISIBLE, controls?.visibility)
		// The page of this app has no say here.
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_LEFT, KEYCODE_BACK)
	}
}
