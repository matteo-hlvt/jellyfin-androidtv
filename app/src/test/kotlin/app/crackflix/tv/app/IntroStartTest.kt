package app.crackflix.tv.app

import android.app.Activity
import android.app.Application.ActivityLifecycleCallbacks
import android.content.Intent
import android.view.KeyEvent
import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import android.view.KeyEvent.KEYCODE_MENU
import android.view.ViewGroup
import androidx.compose.ui.test.onAllNodesWithText
import androidx.core.view.children
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.intro.AppStart
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.intro.IntroCurtain
import app.crackflix.tv.intro.IntroPhase
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.sdk.model.api.UserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowSystemClock
import java.time.Duration
import java.util.concurrent.CountDownLatch

/** The intro while the app opens. */
class IntroStartTest : AppTest() {
	private val home = "Recently added Movies"
	private val start = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LEANBACK_LAUNCHER)
	private val phase get() = koin<Intro>().phase.value

	@Before
	fun showIntro() {
		hasIntro = true
	}

	/** Opens the app from the home screen of the television. */
	private fun open() = launch(start.setClass(application, StartupActivity::class.java))

	/** The app has moved on to its main activity, which has to be done by hand here. */
	private fun followToMain() {
		assertEquals(MainActivity::class.java.name, nextActivity)
		shadowOf(application).clearNextStartedActivities()
		launch<MainActivity>()
	}

	/** The same, with nothing of the app running yet: it still has to find out whether [user] is signed in. */
	private fun openAfterBoot(user: UserDto = jellyfin.userA) {
		store(user)
		val preferences = koin<AuthenticationPreferences>()
		preferences[AuthenticationPreferences.lastServerId] = jellyfin.serverId.toString()
		preferences[AuthenticationPreferences.lastUserId] = user.id.toString()
		val restoring = CoroutineScope(Dispatchers.IO).launch { koin<SessionRepository>().restoreSession(destroyOnly = false) }
		loadKoinModules(module { single { AppStart(get(), get(), get(), get(), get(), restoring) } })
		open()
		followToMain()
	}

	/** Lets the last intro have a picture. */
	private fun playIntro() {
		intros.last().showPicture()
		waitFor("the picture") { phase == IntroPhase.Playing }
	}

	private fun finishIntro() {
		intros.last().finish()
		waitFor("the end of the intro") { phase == IntroPhase.Over }
	}

	private fun activity(): Activity {
		lateinit var current: Activity
		onActivity { current = it }
		return current
	}

	/** Home gets ready behind the intro, up to the focus on its first title. */
	private fun waitForHome() {
		waitForText(home)
		waitFor("the first title") { focused?.startsWith("row-") == true }
	}

	/** Before the video runs there is no page at all. */
	private fun isShown(text: String) =
		compose.onAllNodesWithText(text).fetchSemanticsNodes(atLeastOneRootRequired = false).isNotEmpty()

	private val hasCurtain get() = (activity().window.decorView as ViewGroup).children.any { it is IntroCurtain }

	@Test
	fun homeLoadsBehindTheIntro() {
		openAfterBoot()
		settle(1_000)
		assertFalse("The video comes first", isShown(home))
		assertFalse(intros.single().hasBegun)
		playIntro()
		assertTrue(intros.single().hasBegun)
		waitForText(home)
		settle(3_000)
		assertEquals(IntroPhase.Playing, phase)
		assertTrue(hasCurtain)
		assertFalse(intros.single().isReleased)

		finishIntro()
		assertFalse(hasCurtain)
		assertTrue(intros.single().isReleased)
	}

	@Test
	fun homeAppearsRightAfterTheVideo() {
		openAfterBoot()
		playIntro()
		waitForHome()
		atScreenPace {
			intros.single().finish()
			// The last picture fades away, then Home appears. That takes 300 ms each, and nothing else takes time.
			pass(800)
			assertEquals(IntroPhase.Over, phase)
		}
		assertFalse(hasCurtain)
	}

	@Test
	fun theStartScreenShowsWhenTheSessionTakesLongerThanTheIntro() {
		val server = CountDownLatch(1)
		jellyfin.beforeAnswer = { server.await() }
		openAfterBoot()
		playIntro()
		finishIntro()
		assertFalse(hasCurtain)
		waitForText(application.getString(R.string.app_name_release))
		assertNull(koin<SessionRepository>().currentSession.value)

		server.countDown()
		waitForText(home)
		assertEquals(1, intros.size)
	}

	@Test
	fun aSessionThatEndedLeadsToTheSignInPageAfterTheIntro() {
		val server = CountDownLatch(1)
		jellyfin.beforeAnswer = { server.await() }
		jellyfin.signedOut += jellyfin.userA.id
		openAfterBoot()
		playIntro()
		server.countDown()
		settle(3_000)
		assertEquals(IntroPhase.Playing, phase)
		assertFalse(activity().isFinishing)

		val activity = activity()
		finishIntro()
		waitFor("the sign-in page") { nextActivity == StartupActivity::class.java.name }
		assertTrue(activity.isFinishing)
	}

	@Test
	fun theSignInPageLoadsBehindTheIntro() {
		deployment = Deployment(serverUrl = jellyfin.url, signInUrl = "https://sign-in.example.org/tv")
		open()
		assertNull(nextActivity)
		playIntro()
		waitFor("a code") { jellyfin.quickConnect.isNotEmpty() }
		waitForFocus("code:code")
		finishIntro()
		assertFalse(hasCurtain)
		assertEquals("code:code", focused)
	}

	@Test
	fun whoeverSignsInDuringTheIntroSeesTheRestOfIt() {
		open()
		playIntro()
		// A telephone that approves the code can be faster than the intro.
		store(jellyfin.userB)
		signIn(jellyfin.userB)
		settle(1_000)
		assertEquals(IntroPhase.Playing, phase)
		assertNull(nextActivity)

		intros.single().finish()
		waitFor("the main activity") { nextActivity == MainActivity::class.java.name }
	}

	@Test
	fun theIntroPlaysAgainOnceTheAppWasClosed() {
		openAfterBoot()
		playIntro()
		finishIntro()
		waitForText(home)

		// Left with HOME and still open
		leaveAndReturn()
		assertEquals(1, intros.size)

		// Closed with BACK, while Android keeps its process
		open()
		followToMain()
		assertEquals(2, intros.size)
		playIntro()
		waitForText(home)
		finishIntro()
	}

	@Test
	fun anAppThatIsStillOpenHasNoIntro() {
		openAfterBoot()
		playIntro()
		finishIntro()
		waitForText(home)
		// The home screen of the television puts this activity on top of the main one.
		val callbacks = mockk<ActivityLifecycleCallbacks>(relaxed = true) {
			every { onActivityPreCreated(any(), any()) } answers { shadowOf(firstArg<Activity>()).setIsTaskRoot(false) }
		}
		application.registerActivityLifecycleCallbacks(callbacks)
		open()
		application.unregisterActivityLifecycleCallbacks(callbacks)
		waitFor("the main activity") { nextActivity != null }
		followToMain()
		waitForText(home)
		assertEquals(1, intros.size)
	}

	@Test
	fun anotherProfileHasNoIntro() {
		store(jellyfin.userA)
		// How the app itself opens this page.
		launch<StartupActivity>()
		waitForText("Anna")
		assertTrue(intros.isEmpty())
	}

	@Test
	fun okSkipsTheIntroWithoutTouchingThePage() {
		openAfterBoot()
		// Rather the second half of a double press in the launcher
		press(KEYCODE_DPAD_CENTER)
		assertEquals(IntroPhase.Starting, phase)
		playIntro()
		waitForHome()
		val before = focused
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_MENU)
		assertEquals("Nothing else reaches the page", before, focused)
		assertEquals(IntroPhase.Playing, phase)

		press(KEYCODE_DPAD_CENTER)
		waitFor("the end of the intro") { phase == IntroPhase.Over }
		assertEquals(before, focused)
		waitForText(home)

		press(KEYCODE_DPAD_DOWN)
		assertTrue("The page has the remote again", focused != before)
	}

	@Test
	fun theIntroIsGoneAsSoonAsOkIsDown() {
		openAfterBoot()
		playIntro()
		// At this point the app is busy with Home, and it can take a while until it draws again.
		send(KeyEvent(KeyEvent.ACTION_DOWN, KEYCODE_DPAD_CENTER))
		assertEquals(IntroPhase.Opening, phase)
		assertTrue(intros.single().isReleased)
		send(KeyEvent(KeyEvent.ACTION_UP, KEYCODE_DPAD_CENTER))
		waitForText(home)
	}

	@Test
	fun aDoublePressOnOkOpensNothingOnThePage() {
		openAfterBoot()
		playIntro()
		waitForHome()
		val before = focused
		atScreenPace {
			tap(KEYCODE_DPAD_CENTER)
			pass(200)
			assertEquals("Home is about to appear", IntroPhase.Opening, phase)
			tap(KEYCODE_DPAD_CENTER)
			pass(500)
			assertEquals(IntroPhase.Over, phase)
		}
		settle(1_000)
		assertEquals(before, focused)
		assertFalse(koin<NavigationRepository>().canGoBack)
	}

	@Test
	fun aKeyThatIsHeldWhenTheIntroEndsIsNotForThePage() {
		openAfterBoot()
		playIntro()
		waitForHome()
		val before = focused
		longPress(KEYCODE_DPAD_CENTER) {
			waitFor("the end of the intro") { phase == IntroPhase.Over }
			send(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KEYCODE_DPAD_CENTER, 20))
			settle(2_000)
		}
		settle(1_000)
		assertEquals(before, focused)
		waitForText(home)
	}

	@Test
	fun backClosesTheAppDuringTheIntro() {
		openAfterBoot()
		playIntro()
		waitForText(home)
		settle(1_000)
		val activity = activity()
		press(KEYCODE_BACK)
		assertTrue(activity.isFinishing)
		assertTrue("Nobody hears it any more", intros.single().isReleased)
		settle(3_000)
		assertTrue("The page does not appear", hasCurtain)
	}

	@Test
	fun leavingTheAppEndsTheIntro() {
		openAfterBoot()
		playIntro()
		leaveAndReturn()
		assertTrue(intros.single().isReleased)
		assertEquals(IntroPhase.Over, phase)
		waitForText(home)
		assertFalse(hasCurtain)
	}

	@Test
	fun aShortInterruptionDoesNot() {
		openAfterBoot()
		playIntro()
		interrupt()
		assertEquals(IntroPhase.Playing, phase)
		finishIntro()
		waitForText(home)
	}

	@Test
	fun anIntroThatCannotPlayIsSkipped() {
		openAfterBoot()
		intros.single().fail()
		waitFor("the end of the intro") { phase == IntroPhase.Over }
		waitForText(home)
		assertFalse(hasCurtain)
	}

	@Test
	fun aTelevisionThatStandsStillAtFirstStillShowsTheIntro() {
		openAfterBoot()
		assertEquals(IntroPhase.Starting, phase)
		// The time goes by without the app getting to do anything.
		ShadowSystemClock.advanceBy(Duration.ofSeconds(8))
		settle(500)
		assertEquals(IntroPhase.Starting, phase)
		playIntro()
		finishIntro()
		waitForText(home)
	}

	@Test
	fun anIntroThatGetsStuckIsOverAfterAWhile() {
		openAfterBoot()
		settle(5_000)
		assertEquals("No picture", IntroPhase.Over, phase)
		waitForText(home)

		open()
		followToMain()
		playIntro()
		settle(10_000)
		assertEquals("No end", IntroPhase.Over, phase)
		assertTrue(intros.all { it.isReleased })
		waitForText(home)
	}
}
