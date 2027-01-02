package app.crackflix.tv.intro

import android.app.Application
import android.media.AudioManager
import android.media.MediaPlayer
import android.os.Looper
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.core.content.getSystemService
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.ShadowMediaPlayer.MediaInfo
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.TimeUnit

/** The video of the intro on a television whose own player is simulated. */
@RunWith(RobolectricTestRunner::class)
class PlatformIntroVideoTest {
	private val application: Application = ApplicationProvider.getApplicationContext()
	private val audio = shadowOf(application.getSystemService<AudioManager>())
	private val scope = MainScope()

	/** What happens while the television plays the video. */
	private val course = MediaInfo(VideoTime, PrepareTime)
	private lateinit var player: ShadowMediaPlayer

	// The simulated player needs a file descriptor even when the local video is absent.
	private fun createVideo() = PlatformIntroVideo(application, BuildConfig.CRACKFLIX_INTRO.takeIf { it != 0 } ?: R.drawable.blank10x10)

	@Test
	fun missingIntroFinishesWithoutWaitingForThePlayer() {
		val video = PlatformIntroVideo(application, 0)
		val picture = scope.async { video.awaitPicture() }
		val end = scope.async { video.awaitEnd() }
		pass(1)
		assertFalse(picture.getCompleted())
		assertTrue(end.isCompleted)
		assertFalse(player.isReallyPlaying)
		video.release()
	}

	@Before
	fun setUpTelevision() {
		ShadowMediaPlayer.setMediaInfoProvider { course }
		ShadowMediaPlayer.setCreateListener { _, shadow -> player = shadow }
	}

	@After
	fun stop() = scope.cancel()

	private fun pass(millis: Int) = shadowOf(Looper.getMainLooper()).idleFor(millis.toLong(), TimeUnit.MILLISECONDS)

	/** Puts the video on the screen, which gives it something to draw on. */
	private fun IntroVideo.show() {
		val holder = shadowOf((view as ViewGroup).getChildAt(0) as SurfaceView).fakeSurfaceHolder
		holder.callbacks.forEach { it.surfaceCreated(holder) }
	}

	@Test
	fun itStartsOnceItIsReadyAndOnTheScreen() {
		val early = createVideo()
		early.show()
		assertFalse(player.isReallyPlaying)
		pass(PrepareTime)
		assertTrue(player.isReallyPlaying)
		early.release()

		val late = createVideo()
		pass(PrepareTime)
		assertFalse(player.isReallyPlaying)
		assertNull("Nobody has to be quiet yet", audio.lastAudioFocusRequest?.takeIf { audio.lastAbandonedAudioFocusRequest == null })
		late.show()
		assertTrue(player.isReallyPlaying)
		assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, audio.lastAudioFocusRequest.durationHint)
	}

	@Test
	fun itTellsWhenThereIsAPictureAndWhenItIsOver() {
		course.scheduleInfoAtOffset(100, MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0)
		val video = createVideo().apply { show() }
		val picture = scope.async { video.awaitPicture() }
		val end = scope.async { video.awaitEnd() }
		pass(PrepareTime + 50)
		assertFalse(picture.isCompleted)
		pass(100)
		assertTrue(picture.getCompleted())
		pass(VideoTime - 500)
		assertFalse(end.isCompleted)
		pass(150)
		assertTrue("Nothing happens in its last moments", end.isCompleted)
		assertTrue(player.isReallyPlaying)
	}

	@Test
	fun itIsOverInTimeAfterItHadToStartAgain() {
		val video = createVideo().apply { show() }
		pass(PrepareTime + 2_000)
		scope.launch { video.begin() }
		pass(100)
		val end = scope.async { video.awaitEnd() }
		pass(VideoTime - 500)
		assertFalse(end.isCompleted)
		pass(300)
		assertTrue(end.isCompleted)
	}

	@Test
	fun aTelevisionThatSaysNothingAboutPicturesStillShowsIt() {
		val video = createVideo().apply { show() }
		ReflectionHelpers.setField(player, "videoWidth", 1920)
		val picture = scope.async { video.awaitPicture() }
		pass(PrepareTime + 900)
		assertFalse(picture.isCompleted)
		pass(200)
		assertTrue(picture.getCompleted())
	}

	@Test
	fun soundWithoutAPictureIsNotEnough() {
		val video = createVideo().apply { show() }
		val picture = scope.async { video.awaitPicture() }
		pass(3_500)
		assertFalse(picture.isCompleted)
		assertEquals("And nobody hears it", 0f, player.leftVolume)
	}

	@Test
	fun itGoesOnWithSoundWhileItIsStillBlack() {
		val video = createVideo().apply { show() }
		pass(PrepareTime + 200)
		assertEquals(0f, player.leftVolume)
		scope.launch { video.begin() }
		pass(100)
		assertEquals(1f, player.leftVolume)
		assertTrue("${player.currentPositionRaw}", player.currentPositionRaw in 250..350)
	}

	@Test
	fun itStartsAgainWhenTheTelevisionStoodStill() {
		val video = createVideo().apply { show() }
		pass(PrepareTime + 2_000)
		val begin = scope.launch { video.begin() }
		pass(100)
		assertTrue(begin.isCompleted)
		assertEquals(1f, player.leftVolume)
		assertTrue("${player.currentPositionRaw}", player.currentPositionRaw < 300)
	}

	@Test
	fun aProblemIsTheEnd() {
		course.scheduleErrorAtOffset(100, MediaPlayer.MEDIA_ERROR_UNKNOWN, 0)
		val video = createVideo().apply { show() }
		val picture = scope.async { video.awaitPicture() }
		val end = scope.async { video.awaitEnd() }
		pass(PrepareTime + 200)
		assertFalse(picture.getCompleted())
		assertTrue(end.isCompleted)
		video.release()
	}

	@Test
	fun aTelevisionThatCannotDecodeItIsDoneAtOnce() {
		course.scheduleInfoAtOffset(100, MediaPlayer.MEDIA_INFO_VIDEO_NOT_PLAYING, 0)
		val video = createVideo().apply { show() }
		ReflectionHelpers.setField(player, "videoWidth", 1920)
		val picture = scope.async { video.awaitPicture() }
		val end = scope.async { video.awaitEnd() }
		pass(PrepareTime + 200)
		assertFalse(picture.getCompleted())
		assertTrue(end.isCompleted)
		assertTrue("The player itself goes on", player.isReallyPlaying)
		assertEquals("But nobody hears it", 0f, player.leftVolume)
	}

	@Test
	fun aPictureThatGetsLostIsTheEnd() {
		course.scheduleInfoAtOffset(100, MediaPlayer.MEDIA_INFO_VIDEO_RENDERING_START, 0)
		course.scheduleInfoAtOffset(3_000, MediaPlayer.MEDIA_INFO_VIDEO_NOT_PLAYING, 0)
		val video = createVideo().apply { show() }
		val picture = scope.async { video.awaitPicture() }
		val end = scope.async { video.awaitEnd() }
		pass(PrepareTime + 2_900)
		assertTrue(picture.getCompleted())
		assertFalse(end.isCompleted)
		pass(200)
		assertTrue(end.isCompleted)
	}

	@Test
	fun aVideoThatCannotBeOpenedIsOverAtOnce() {
		ShadowMediaPlayer.setMediaInfoProvider { null }
		val video = createVideo().apply { show() }
		val picture = scope.async { video.awaitPicture() }
		pass(1)
		assertFalse(picture.getCompleted())
		video.release()
	}

	@Test
	fun nothingIsLeftBehind() {
		val video = createVideo().apply { show() }
		pass(PrepareTime + 1_000)
		val end = scope.async { video.awaitEnd() }
		video.release()
		assertEquals(ShadowMediaPlayer.State.END, player.state)
		assertNotNull("Other music may be loud again", audio.lastAbandonedAudioFocusRequest)
		pass(1)
		assertTrue(end.isCompleted)
	}

	private companion object {
		const val VideoTime = 7_256
		const val PrepareTime = 50
	}
}
