package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import app.crackflix.tv.config.Deployment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior
import org.jellyfin.androidtv.ui.browsing.MainActivity
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.UserDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.concurrent.CountDownLatch

class SignInFlowTest : AppTest() {
	@Test
	fun aNewTvSignsInAsWhoeverApprovesItsCode() {
		deployment = Deployment(serverUrl = jellyfin.url, signInUrl = "https://sign-in.example.org/tv", byline = "by example.org")
		launch<StartupActivity>()
		waitForText("Fixture")
		waitFor("a code") { jellyfin.quickConnect.isNotEmpty() }
		waitForFocus("code:code")
		capture("app-sign-in")

		// OK has nothing to do here, and must not ask for another number
		press(KEYCODE_DPAD_CENTER)
		assertEquals("one attempt", 1, jellyfin.quickConnect.size)

		jellyfin.approve(jellyfin.quickConnect.values.single(), jellyfin.userB)
		waitFor("the main activity") { nextActivity == MainActivity::class.java.name }
		assertEquals(jellyfin.userB.id, koin<SessionRepository>().currentSession.value?.userId)
	}

	@Test
	fun thePictureOfTheServerIsBehindTheCodeAsSoonAsItHasOne() {
		// This TV heard a moment ago that there is none
		store(jellyfin.userA)
		koin<AuthenticationStore>().run {
			val server = getServer(jellyfin.serverId)!!
			putServer(jellyfin.serverId, server.copy(splashscreenEnabled = false, lastRefreshed = System.currentTimeMillis()))
			removeUser(jellyfin.serverId, jellyfin.userA.id)
		}
		jellyfin.hasSplashscreen = true
		launch<StartupActivity>()
		waitForFocus("code:code")
		waitFor("the picture") { jellyfin.requests.any { "/Branding/Splashscreen?drawn=1798729837" in it } }
		settle()
		capture("app-sign-in-splashscreen")
	}

	@Test
	fun aKnownTvOffersItsProfiles() {
		store(jellyfin.userA)
		store(jellyfin.userB)
		launch<StartupActivity>()
		waitForText("Anna")
		capture("app-profiles")
		press(KEYCODE_DPAD_DOWN)
		waitFor("the small code") { focused?.startsWith("add") == true }
		press(KEYCODE_BACK)
		waitForFocus("code:code")
	}

	@Test
	fun aProfilePickedWhileACodeIsApprovedWaitsAndLosesToIt() {
		openProfiles()
		val signingIn = slowDown("AuthenticateWithQuickConnect")
		jellyfin.approve(jellyfin.quickConnect.values.single(), jellyfin.userB)
		// The TV looks every few seconds whether somebody approved
		waitFor("the approval") { signingIn.count == 0L }
		press(KEYCODE_DPAD_CENTER)
		assertOpensAs(jellyfin.userB)
	}

	@Test
	fun aCodeApprovedWhileAProfileOpensDoesNotTakeItsPlace() {
		openProfiles()
		val looking = slowDown("QuickConnect/Connect")
		jellyfin.approve(jellyfin.quickConnect.values.single(), jellyfin.userB)
		waitFor("the look") { looking.count == 0L }
		press(KEYCODE_DPAD_CENTER)
		assertOpensAs(jellyfin.userA)
	}

	@Test
	fun aCodeStillWorksAfterAProfileThatNeedsOne() {
		openProfiles { koin<AuthenticationStore>().run { putUser(jellyfin.serverId, it.id, getUser(jellyfin.serverId, it.id)!!.copy(accessToken = null)) } }
		press(KEYCODE_DPAD_CENTER)
		waitForFocus("code:code")
		jellyfin.approve(jellyfin.quickConnect.values.last(), jellyfin.userB)
		assertOpensAs(jellyfin.userB)
	}

	@Test
	fun turningBackWhileAProfileOpensStaysOnTheSignInPages() {
		openProfiles()
		val opening = slowDown("Users/Me")
		press(KEYCODE_DPAD_CENTER)
		waitFor("the profile to open") { opening.count == 0L }
		press(KEYCODE_BACK)
		waitForFocus("code:code")
		waitABit()
		assertNull(koin<SessionRepository>().currentSession.value)
		assertNull(koin<UserRepository>().currentUser.value)
		assertEquals("An app that is opened again would wait forever", SessionRepositoryState.READY, koin<SessionRepository>().state.value)
		assertNull(nextActivity)

		jellyfin.approve(jellyfin.quickConnect.values.last(), jellyfin.userB)
		assertOpensAs(jellyfin.userB)
	}

	@Test
	fun closingTheAppLateDoesNotTakeHalfOfTheNextSignIn() {
		openProfiles()
		koin<AuthenticationPreferences>()[AuthenticationPreferences.autoLoginUserBehavior] = UserSelectBehavior.DISABLED
		val opening = slowDown("DisplayPreferences")
		press(KEYCODE_DPAD_CENTER)
		waitFor("the profile to open") { opening.count == 0L }
		// What the main activity does when it stops, which can be seconds after the profiles appeared
		CoroutineScope(Dispatchers.IO).launch { koin<SessionRepository>().restoreSession(destroyOnly = true) }
		waitABit()
		assertEquals(koin<UserRepository>().currentUser.value?.id, koin<SessionRepository>().currentSession.value?.userId)
	}

	@Test
	fun comingBackFromTheCodeContinuesAtTheSameProfile() {
		openProfiles { store(jellyfin.userB) }
		press(KEYCODE_DPAD_RIGHT)
		val second = focused
		assertEquals("profiles", second?.substringBefore(':'))
		press(KEYCODE_BACK)
		waitForFocus("code:code")
		press(KEYCODE_DPAD_DOWN, KEYCODE_DPAD_CENTER)
		waitFor("the same profile") { focused == second }
	}

	/** Starts on a TV that knows user A, with a code for somebody else in the corner. */
	private fun openProfiles(prepare: (UserDto) -> Unit = {}) {
		store(jellyfin.userA)
		prepare(jellyfin.userA)
		launch<StartupActivity>()
		waitFor("a code") { jellyfin.quickConnect.isNotEmpty() }
		waitFor("focus on a profile") { focused?.startsWith("profiles:") == true }
	}

	/** Lets every answer of the server take a while. Returns what counts down at the first request for [part]. */
	private fun slowDown(part: String) = CountDownLatch(1).also { asked ->
		jellyfin.beforeAnswer = {
			if (part in it) asked.countDown()
			Thread.sleep(Latency)
		}
	}

	/** Longer than any sign-in takes, for things that must not happen. */
	private fun waitABit() {
		Thread.sleep(Latency * 8)
		settle()
	}

	private fun assertOpensAs(user: UserDto) {
		waitFor("the main activity", timeout = 20_000) { nextActivity == MainActivity::class.java.name }
		// Another sign-in would still be on its way
		waitABit()
		assertEquals("user", user.id, koin<UserRepository>().currentUser.value?.id)
		assertEquals("session", user.id, koin<SessionRepository>().currentSession.value?.userId)
		assertEquals("requests", jellyfin.tokenOf(user), koin<ApiClient>().accessToken)
	}

	private companion object {
		const val Latency = 400L
	}
}
