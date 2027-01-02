package app.crackflix.tv.app

import android.app.Activity
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_MEDIA_NEXT
import android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.intro.IntroPhase
import app.crackflix.tv.item
import app.crackflix.tv.userData
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.RefreshRateSwitchingBehavior
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.ControllerPlayback
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.MediaType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.robolectric.shadows.ShadowDisplayManager
import org.robolectric.shadows.ShadowDisplayManager.ModeBuilder
import java.util.concurrent.CountDownLatch
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** The intro before a movie or an episode. */
class IntroPlaybackTest : PlayerTest() {
	private val movie = jellyfin.library.movies.first()
	private val phase get() = koin<Intro>().phase.value

	/** What the app told the server about playing something. */
	private val reports get() = jellyfin.requests.filter { "/Sessions/Playing" in it }

	private fun hasRequested(path: String) = jellyfin.requests.any { path in it }

	@Before
	fun showIntro() {
		hasIntro = true
	}

	/** Starts [item] and lets the intro have a picture. */
	private fun playWithIntro(item: BaseItemDto, from: Duration? = null) {
		play(item, from)
		waitFor("the intro") { intros.isNotEmpty() }
		intros.single().showPicture()
		waitFor("the picture") { phase == IntroPhase.Playing }
	}

	/** Calls [check] at the moment from which the title may be seen and heard. */
	private fun whenItMayRun(check: (Activity) -> Unit) = onActivity { activity ->
		MainScope().launch {
			koin<Intro>().awaitEnd()
			check(activity)
		}
	}

	private fun finishIntro() {
		intros.last().finish()
		waitFor("the end of the intro") { phase == IntroPhase.Over }
	}

	/** Starts [item] from its beginning, whatever it is. */
	private fun openAnything(item: BaseItemDto) {
		jellyfin.library.movies += item
		openApp()
		waitForText("Recently added Movies")
		koin<VideoQueueManager>().setCurrentVideoQueue(listOf(item))
		onActivity { koin<NavigationRepository>().navigate(Destinations.videoPlayer(0)) }
		waitFor("the player") { controller?.hasFragment() == true }
	}

	@Test
	fun aMovieLoadsBehindTheIntroAndStartsAfterIt() {
		playWithIntro(movie)
		waitFor("the stream") { hasRequested("/Videos/${movie.id}/stream") }
		watch(3.seconds)
		assertEquals(IntroPhase.Playing, phase)
		assertFalse(controller!!.isPlaying)
		assertEquals(Duration.ZERO, position)
		assertEquals("The server hears nothing yet", emptyList<String>(), reports)

		intros.single().finish()
		waitForPicture(movie)
		assertTrue("$position", position < 5.seconds)
		assertTrue(intros.single().isReleased)
		waitFor("the report") { reports.isNotEmpty() }
		waitFor("the page") { phase == IntroPhase.Over }
		assertEquals(1, intros.size)
	}

	@Test
	fun theMovieOnlyRunsOnceTheTelevisionIsReadyForIt() {
		playWithIntro(movie)
		waitFor("the stream") { hasRequested("/Videos/${movie.id}/stream") }
		watch(3.seconds)
		val playback = ControllerPlayback(controller!!, koin()) { null }
		assertTrue("The intro has the decoder", playback.isStalled)

		var isReady = false
		whenItMayRun { isReady = !playback.isStalled }
		finishIntro()
		assertTrue(isReady)
		waitForPicture(movie)
	}

	@Test
	fun theLoadingScreenShowsWhenTheMovieTakesLongerThanTheIntro() {
		val stream = CountDownLatch(1)
		jellyfin.beforeAnswer = { if ("/Videos/" in it) stream.await() }
		playWithIntro(movie)
		finishIntro()
		waitForText("Loading")
		assertFalse(controller!!.isPlaying)
		stream.countDown()
		waitForPicture(movie)
	}

	@Test
	fun aMovieThatGoesOnHasNoIntro() {
		jellyfin.watched[jellyfin.userA.id to movie.id] = userData(position = 30 * TicksPerMinute)
		play(movie)
		waitForPicture(movie)
		assertTrue("$position", position >= 29.minutes)
		assertTrue(intros.isEmpty())
	}

	@Test
	fun aMovieThatStartsOverHasOne() {
		jellyfin.watched[jellyfin.userA.id to movie.id] = userData(position = 30 * TicksPerMinute)
		playWithIntro(movie, from = Duration.ZERO)
		finishIntro()
		waitForPicture(movie)
		assertTrue("$position", position < 5.seconds)
	}

	@Test
	fun okSkipsTheIntroAndNothingElse() {
		playWithIntro(movie)
		press(KEYCODE_DPAD_DOWN)
		assertEquals(IntroPhase.Playing, phase)
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(movie)
		assertTrue(intros.single().isReleased)
		assertFalse(controller!!.isPaused)
		assertEquals("screen:page", focused)

		waitFor("the page") { phase == IntroPhase.Over }
		press(KEYCODE_MEDIA_PLAY_PAUSE)
		assertTrue(controller!!.isPaused)
	}

	@Test
	fun backLeavesDuringTheIntro() {
		playWithIntro(movie)
		waitFor("the stream") { hasRequested("/Videos/${movie.id}/stream") }
		press(KEYCODE_BACK)
		assertTrue(intros.single().isReleased)
		assertEquals(IntroPhase.Over, phase)
		waitForText("Recently added Movies")
		watch(3.seconds)
		assertFalse(koin<NavigationRepository>().canGoBack)
		assertEquals("The movie never started", emptyList<String>(), reports.filter { "Stopped" !in it })
		assertTrue("So the server keeps the position it has", jellyfin.stops.single().failed)
		assertEquals(null, controller?.currentStreamInfo)
	}

	@Test
	fun trailersDoNotGetAnIntroOfTheirOwn() {
		val trailer = item(901, BaseItemKind.VIDEO, "Coming soon").copy(runTimeTicks = TicksPerMinute, mediaType = MediaType.VIDEO)
		jellyfin.library.extras[movie.id] = listOf(trailer)
		jellyfin.trailers = listOf(trailer.id)
		playWithIntro(movie)
		finishIntro()
		waitForPicture(trailer)
		seek(1.minutes - 3.seconds)
		watch(5.seconds)
		waitForPicture(movie)
		assertEquals(1, intros.size)
	}

	@Test
	fun theNextEpisodeStartsWithoutIt() {
		val (first, second, third) = episodes
		playWithIntro(first)
		finishIntro()
		waitForPicture(first)
		press(KEYCODE_MEDIA_NEXT)
		waitForPicture(second)
		// By itself
		seek(second.length - 15.seconds)
		waitForFocus("prompt:action")
		watch(15.seconds)
		waitForPicture(third)
		assertEquals(1, intros.size)
	}

	@Test
	fun aTrailerStartsWithoutIt() {
		openAnything(jellyfin.library.playable(item(902, BaseItemKind.TRAILER, "Trailer").copy(runTimeTicks = TicksPerMinute)))
		assertTrue(intros.isEmpty())
	}

	@Test
	fun liveTelevisionStartsWithoutIt() {
		openAnything(item(900, BaseItemKind.TV_CHANNEL, "News").copy(runTimeTicks = 60 * TicksPerMinute))
		assertTrue(intros.isEmpty())
	}

	@Test
	fun anEpisodeThatDoesNotExistStartsWithoutIt() {
		openAnything(episodes.first().copy(locationType = LocationType.VIRTUAL))
		assertTrue(intros.isEmpty())
	}

	@Test
	fun anIntroThatCannotPlayIsSkipped() {
		hasIntro = false
		play(movie)
		waitForPicture(movie)
		assertEquals(1, intros.size)
		assertTrue(intros.single().isReleased)
	}

	@Test
	fun anIntroThatGetsStuckDoesNotKeepTheMovieWaiting() {
		play(movie)
		waitFor("the intro") { intros.isNotEmpty() }
		watch(5.seconds)
		waitForPicture(movie)
	}

	@Test
	fun aProblemWithTheMovieEndsTheIntro() {
		jellyfin.isPlayable = false
		play(movie)
		waitFor("the intro") { intros.isNotEmpty() }
		intros.single().showPicture()
		waitForText("Playback failed")
		waitFor("the end of the intro") { phase == IntroPhase.Over }
		assertEquals("screen:retry", focused)

		// Another attempt is not another start.
		jellyfin.isPlayable = true
		press(KEYCODE_DPAD_CENTER)
		waitForPicture(movie)
		assertEquals(1, intros.size)
	}

	@Test
	fun leavingTheAppEndsTheIntroToo() {
		playWithIntro(movie)
		leaveAndReturn()
		assertTrue(intros.single().isReleased)
		assertEquals(IntroPhase.Over, phase)
		waitForText("Recently added Movies")
	}

	@Test
	fun theRefreshRateChangesBetweenTheIntroAndTheMovie() {
		val modes = listOf(60f, 23.976f).mapIndexed { index, rate ->
			ModeBuilder.modeBuilder(index + 1).setWidth(3840).setHeight(2160).setRefreshRate(rate).build()
		}
		ShadowDisplayManager.setSupportedModes(0, *modes.toTypedArray())
		preferences[UserPreferences.refreshRateSwitchingBehavior] = RefreshRateSwitchingBehavior.SCALE_ON_TV
		playWithIntro(movie)
		waitFor("the stream") { hasRequested("/Videos/${movie.id}/stream") }
		watch(3.seconds)
		var mode = -1
		onActivity { mode = it.window.attributes.preferredDisplayModeId }
		assertEquals(0, mode)

		whenItMayRun { mode = it.window.attributes.preferredDisplayModeId }
		finishIntro()
		assertEquals(modes.last().modeId, mode)
		waitForPicture(movie)
	}
}
