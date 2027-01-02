package app.crackflix.tv.intro

import android.app.Activity
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.withResumed
import androidx.lifecycle.withStarted
import app.crackflix.tv.login.SplashPage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.auth.model.AuthenticationStoreUser
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.jellyfin.sdk.model.serializer.toUUIDOrNull

/**
 * Opens the app with the intro while everything loads behind it. Usually that is Home, so the main activity opens right away, before it is
 * known whether the last session still works. Without a session to restore, the intro plays in front of the sign-in page instead.
 *
 * @param restoring ends when the app has tried to restore the last session.
 */
class AppStart(
	private val intro: Intro,
	private val sessions: SessionRepository,
	private val users: UserRepository,
	private val preferences: AuthenticationPreferences,
	private val store: AuthenticationStore,
	private val restoring: Job,
) {
	private var isFirst = true
	private var playsIntro = false

	/** Whether the main activity is there although it is not clear yet if somebody is signed in. */
	var isWaiting = false
		private set

	/**
	 * To be called by [activity], which is what opens the app, before it shows anything.
	 *
	 * @return whether it should move on to the main activity right away.
	 */
	fun begin(activity: Activity): Boolean {
		playsIntro = isOpenedBy(activity)
		isFirst = false
		// The page of a library can only be found with a session.
		isWaiting = playsIntro && expectsSession && !activity.intent.getBooleanExtra(StartupActivity.EXTRA_ITEM_IS_USER_VIEW, false)
		return isWaiting
	}

	/**
	 * Calls [show] for the pages of [activity]. If the app has just been opened, the intro comes first. Pages are a lot of work for a
	 * television at the beginning, so they follow as soon as the video runs, and load behind it.
	 */
	fun open(activity: ComponentActivity, show: () -> Unit) {
		if (!playsIntro) return show()
		playsIntro = false
		intro.playAtStart(activity)
		activity.lifecycleScope.launch {
			intro.phase.first { it != IntroPhase.Starting }
			activity.lifecycle.withStarted(show)
		}
	}

	/**
	 * The same for the main activity, whose pages need a session. If there is still none after the intro, the start screen shows until then.
	 *
	 * @param onSignedOut there will be no session.
	 */
	fun openMain(activity: ComponentActivity, onSignedOut: () -> Unit, show: () -> Unit) = open(activity) {
		if (!isWaiting) return@open show()
		activity.lifecycleScope.launch {
			val startScreen = launch {
				intro.awaitEnd()
				activity.setContent { SplashPage() }
			}
			val isSignedIn = awaitSession()
			startScreen.cancel()
			if (isSignedIn) activity.lifecycle.withStarted(show) else activity.lifecycle.withResumed(onSignedOut)
		}
	}

	/** Not when the app was still open behind the home screen of the television, or when it asks for another profile itself. */
	private fun isOpenedBy(activity: Activity) = activity.intent.action != null && (isFirst || activity.isTaskRoot)

	/** Whether somebody is signed in or probably will be, as far as this television knows. The server may see that differently. */
	private val expectsSession get() = sessions.currentSession.value != null || restoring.isActive && lastUser()?.accessToken != null

	/** Whose session the [SessionRepository] restores. */
	private fun lastUser(): AuthenticationStoreUser? {
		if (preferences[AuthenticationPreferences.alwaysAuthenticate]) return null
		val (server, user) = when (preferences[AuthenticationPreferences.autoLoginUserBehavior]) {
			UserSelectBehavior.DISABLED -> return null
			UserSelectBehavior.LAST_USER -> AuthenticationPreferences.lastServerId to AuthenticationPreferences.lastUserId
			UserSelectBehavior.SPECIFIC_USER -> AuthenticationPreferences.autoLoginServerId to AuthenticationPreferences.autoLoginUserId
		}
		return store.getUser(preferences[server].toUUIDOrNull() ?: return null, preferences[user].toUUIDOrNull() ?: return null)
	}

	/** Returns whether somebody is signed in, once the app has tried to restore the last session. */
	private suspend fun awaitSession(): Boolean {
		restoring.join()
		val isSignedIn = sessions.currentSession.value != null && users.currentUser.value != null
		// The sign-in page is not in this activity, so it would cut the intro short.
		if (!isSignedIn) intro.awaitEnd()
		isWaiting = false
		return isSignedIn
	}
}
