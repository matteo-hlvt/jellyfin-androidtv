package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.preference.constant.StillWatchingBehavior
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.extensions.ticks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class NextEpisodeFlowTest : PlayerTest() {
	/** The app has said once that something stopped: this [episode], within a second of its end. */
	private fun assertFinished(episode: BaseItemDto) {
		val stop = jellyfin.stops.single()
		assertEquals(episode.id, stop.itemId)
		val left = episode.length - stop.positionTicks!!.ticks
		// The player notices the end a little late.
		assertTrue("$left", left.absoluteValue <= 1.seconds)
	}

	@Test
	fun theIntroIsSkippedAndTheCreditsLeadToTheNextEpisode() {
		val (episode, next) = episodes
		val credits = episode.length - 1.minutes
		jellyfin.segments[episode.id] = listOf(
			part(episode, MediaSegmentType.INTRO, 5.seconds, 95.seconds),
			part(episode, MediaSegmentType.OUTRO, credits, episode.length),
		)
		play(episode)
		waitForPicture(episode)
		waitForText("Skip intro")
		waitForFocus("prompt:action")
		capture("app-player-skip-intro")
		press(KEYCODE_DPAD_CENTER)
		waitForPosition(95.seconds)
		waitForFocus("screen:page")

		seek(credits + 10.seconds)
		waitForFocus("prompt:action")
		capture("app-player-up-next")
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(next)
		assertTrue("$position", position < 1.minutes)
		// It counts as watched.
		assertFinished(episode)
		press(KEYCODE_BACK)
		waitForText("Recently added Movies")
	}

	@Test
	fun theNextEpisodeStartsByItself() {
		val (episode, next) = episodes
		play(episode, from = episode.length - 15.seconds)
		waitForPicture(episode)
		waitForFocus("prompt:action")
		watch(15.seconds)
		waitForPicture(next)
		assertFinished(episode)
	}

	@Test
	fun anOfferThatIsTurnedDownWaitsAtTheEnd() {
		val (episode, next) = episodes
		play(episode, from = episode.length - 15.seconds)
		waitForPicture(episode)
		waitForFocus("prompt:action")
		press(KEYCODE_BACK)
		assertEquals("screen:page", focused)
		watch(15.seconds)
		waitForFocus("screen:next")
		settle(60_000)
		capture("app-player-end")
		assertEquals("screen:next", focused)

		press(KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForPicture(episode)
		assertTrue("$position", position < 1.minutes)
		seek(episode.length - 3.seconds)
		watch(5.seconds)
		waitForPicture(next)
	}

	@Test
	fun aShortInterruptionLeavesTheEndScreenOpen() {
		val (episode) = episodes
		play(episode, from = episode.length - 15.seconds)
		waitForPicture(episode)
		waitForFocus("prompt:action")
		press(KEYCODE_BACK)
		watch(15.seconds)
		waitForFocus("screen:next")
		interrupt()
		assertEquals("screen:next", focused)
	}

	@Test
	fun theNextEpisodeKeepsItsPlaceAfterSkippedCredits() {
		val (episode, next) = episodes
		preferences[UserPreferences.nextUpBehavior] = NextUpBehavior.DISABLED
		koin<MediaSegmentRepository>().setDefaultSegmentTypeAction(MediaSegmentType.OUTRO, MediaSegmentAction.SKIP)
		jellyfin.segments[episode.id] = listOf(part(episode, MediaSegmentType.OUTRO, episode.length - 1.minutes, episode.length))
		play(episode, from = episode.length - 65.seconds)
		waitForPicture(episode)
		waitForPicture(next)
		waitForPosition(20.seconds)
		assertFinished(episode)
		press(KEYCODE_BACK)
		waitFor("the end of the next one") { jellyfin.stops.size == 2 }
		val stop = jellyfin.stops.last()
		assertEquals(next.id, stop.itemId)
		assertTrue("${stop.positionTicks?.ticks}", stop.positionTicks!!.ticks in 20.seconds..1.minutes)
	}

	@Test
	fun theLastEpisodeReturnsToWhereItWasOpened() {
		val last = episodes.last()
		play(last, from = last.length - 10.seconds)
		waitForPicture(last)
		watch(12.seconds)
		waitForText("Recently added Movies")
		assertFinished(last)
	}

	@Test
	fun somebodyHasToSayThatTheyAreStillWatching() {
		val (episode, next) = episodes
		preferences[UserPreferences.stillWatchingBehavior] = StillWatchingBehavior.SHORT
		play(episode, from = episode.length - 15.seconds)
		waitForPicture(episode)
		koin<InteractionTrackerViewModel>().run { repeat(2) { onEpisodeWatched() } }
		watch(15.seconds)
		waitForText("Are you still watching?")
		capture("app-player-still-watching")
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(next)

		koin<InteractionTrackerViewModel>().run { repeat(2) { onEpisodeWatched() } }
		seek(next.length - 5.seconds)
		watch(6.seconds)
		waitForText("Are you still watching?")
		settle(15_000)
		waitForText("Recently added Movies")
	}

	@Test
	fun theNextEpisodeStartsWithoutAnOfferWhenThoseAreOff() {
		val (episode, next) = episodes
		preferences[UserPreferences.nextUpBehavior] = NextUpBehavior.DISABLED
		// The original client stops here and shows nothing any more.
		preferences[UserPreferences.stillWatchingBehavior] = StillWatchingBehavior.LONG
		play(episode, from = episode.length - 10.seconds)
		waitForPicture(episode)
		watch(12.seconds)
		waitForPicture(next)
		assertTrue("$position", position < 1.minutes)
	}
}
