package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_MEDIA_NEXT
import io.mockk.every
import io.mockk.spyk
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.VideoManager
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.robolectric.util.ReflectionHelpers
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Moving on while the server or the player is still busy with something else. */
class QueueFlowTest : PlayerTest() {
	private val first = episodes[0]
	private val second = episodes[1]
	private val third = episodes[2]

	private fun asksFor(item: BaseItemDto, request: String) = "/Items/${item.id}/PlaybackInfo" in request

	/** The third episode plays from its start, and nothing else has taken its place or covers it. */
	private fun assertThirdPlays() {
		watch(5.seconds)
		waitForPicture(third)
		assertEquals(third.id, controller!!.currentStreamInfo?.itemId)
		assertEquals("screen:page", focused)
		assertTrue("$position", position < 1.minutes)
	}

	@Test
	fun aLateAnswerForASkippedEpisodeIsIgnored() {
		play(first)
		waitForPicture(first)
		val answer = CountDownLatch(1)
		jellyfin.beforeAnswer = { if (asksFor(second, it)) answer.await() }
		press(KEYCODE_MEDIA_NEXT, KEYCODE_MEDIA_NEXT)
		waitForPicture(third)
		answer.countDown()
		assertThirdPlays()
	}

	@Test
	fun aLateFailureOfASkippedEpisodeIsNotShown() {
		play(first)
		waitForPicture(first)
		val answer = CountDownLatch(1)
		jellyfin.beforeAnswer = {
			if (asksFor(second, it)) {
				answer.await()
				jellyfin.isPlayable = false
			}
		}
		press(KEYCODE_MEDIA_NEXT, KEYCODE_MEDIA_NEXT)
		waitForPicture(third)
		answer.countDown()
		assertThirdPlays()
	}

	@Test
	fun theIntroOfASkippedEpisodeIsNotSkippedInTheNext() {
		koin<MediaSegmentRepository>().setDefaultSegmentTypeAction(MediaSegmentType.INTRO, MediaSegmentAction.SKIP)
		jellyfin.segments[second.id] = listOf(part(second, MediaSegmentType.INTRO, 5.seconds, 95.seconds))
		play(first)
		waitForPicture(first)
		val answer = CountDownLatch(1)
		jellyfin.beforeAnswer = { if ("/PlaybackInfo" in it) answer.await() }
		press(KEYCODE_MEDIA_NEXT, KEYCODE_MEDIA_NEXT)
		answer.countDown()
		waitForPicture(third)
		waitForPosition(10.seconds)
		assertThirdPlays()
	}

	/** Has the server make a new stream for every seek, as for some of those it converts. */
	private fun disableSeeking() {
		val player = ReflectionHelpers.getField<VideoManager>(controller, "mVideoManager")
		ReflectionHelpers.setField(PlaybackController::class.java, controller, "mVideoManager", spyk(player) { every { isSeekable } returns false })
	}

	@Test
	fun aSeekThatIsStillUnderWayStaysInItsEpisode() {
		play(second)
		waitForPicture(second)
		disableSeeking()
		val answer = CountDownLatch(1)
		jellyfin.beforeAnswer = { if (asksFor(second, it)) answer.await() }
		seek(20.minutes)
		settle()
		press(KEYCODE_MEDIA_NEXT)
		waitForPicture(third)
		answer.countDown()
		assertThirdPlays()
	}

	@Test
	fun aSeekThatFailsSaysSo() {
		play(second)
		waitForPicture(second)
		disableSeeking()
		jellyfin.isPlayable = false
		seek(20.minutes)
		waitForFocus("screen:retry")
	}

	@Test
	fun theFailureOfOneEpisodeDoesNotCoverTheNext() {
		jellyfin.isPlayable = false
		play(second)
		waitForText("Playback failed")
		jellyfin.isPlayable = true
		press(KEYCODE_MEDIA_NEXT)
		waitForPicture(third)
		assertThirdPlays()
	}

	@Test
	fun nextAndBackLeavesThePlayer() {
		play(first)
		waitForPicture(first)
		val answer = CountDownLatch(1)
		jellyfin.beforeAnswer = { if (asksFor(second, it)) answer.await() }
		press(KEYCODE_MEDIA_NEXT, KEYCODE_BACK)
		waitForText("Recently added Movies")
		answer.countDown()
		watch(3.seconds)
		assertEquals(null, controller?.currentStreamInfo)
		assertEquals(first.id, jellyfin.stops.single().itemId)
	}
}
