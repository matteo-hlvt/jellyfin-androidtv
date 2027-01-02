package app.crackflix.tv

import android.app.Activity
import androidx.activity.OnBackPressedCallback
import androidx.activity.OnBackPressedDispatcher
import androidx.activity.addCallback
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.compose.LifecycleStartEffect
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.ItemChanges
import app.crackflix.tv.navigation.CrackflixFragment
import app.crackflix.tv.navigation.CrackflixNavigator
import app.crackflix.tv.navigation.Opening
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.navigation.openingOf
import app.crackflix.tv.navigation.route
import app.crackflix.tv.playback.PlaybackStarter
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.shell.LocalMessageHost
import app.crackflix.tv.ui.shell.MessageHost
import app.crackflix.tv.ui.shell.RailDestination
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.ui.navigation.ActivityDestinations
import org.jellyfin.androidtv.ui.navigation.Destination
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import org.koin.compose.koinInject
import timber.log.Timber
import java.util.UUID
import kotlin.time.Duration

/** What pages ask of the rest of the app: opening something else, playing, and telling the user how something went. */
@Stable
class AppActions internal constructor(
	private val activity: Activity,
	private val back: OnBackPressedDispatcher,
	private val scope: CoroutineScope,
	private val navigator: CrackflixNavigator,
	private val messages: MessageHost,
	private val strings: Strings,
	private val navigation: NavigationRepository,
	private val playbackStarter: PlaybackStarter,
	private val sessionRepository: SessionRepository,
	private val mediaManager: MediaManager,
) {
	/** Something that plays once the server has answered. [onBack] listens for BACK until then. */
	private class Start(val what: Any, val job: Job, val onBack: OnBackPressedCallback)

	private var starting: Start? = null

	/** Opens one of our pages. */
	fun open(route: Route) = if (route is Route.Root) openRoot(route) else navigator.open(route)

	/** Opens a screen of the original client. */
	fun open(destination: Destination.Fragment) = navigation.navigate(destination)

	/** Opens whatever shows [item] best. */
	fun open(item: BaseItemDto) = when (val opening = openingOf(item)) {
		is Opening.Page -> open(opening.route)
		is Opening.Original -> open(opening.destination)
		Opening.Play -> play(item.id)
	}

	/** Shows [destination] in place of the current page, which turned out not to be the right one. */
	fun replace(destination: Destination.Fragment) {
		when {
			navigator.back() -> navigation.navigate(destination)
			navigation.canGoBack -> navigation.navigate(destination, replace = true)
			// The first page there is, such as for something the search of the television found. BACK leads to Home from there.
			else -> {
				navigator.openRoot(Route.Home)
				navigation.navigate(destination)
			}
		}
	}

	fun open(destination: RailDestination) {
		val route = destination.route
		if (route == null) switchProfile() else openRoot(route)
	}

	private fun openRoot(route: Route.Root) {
		// On top of a screen of the original client the rail starts over, so BACK does not end up there.
		if (navigation.canGoBack) navigation.reset(CrackflixFragment.destination(route), clearHistory = true) else navigator.openRoot(route)
	}

	/** Closes the current page. */
	fun back() {
		if (!navigator.back() && !navigation.goBack()) navigator.openRoot(Route.Home)
	}

	/**
	 * Plays the item [id], unless the user moves on before the server has answered: BACK, another page or something else to play all
	 * take its place. Pressing the same button again changes nothing.
	 *
	 * @param from where to start. Null continues where the profile stopped watching.
	 */
	fun play(id: UUID, from: Duration? = null, shuffle: Boolean = false) {
		val what = Triple(id, from, shuffle)
		if (starting?.what == what) return
		cancelPlay()
		val onBack = back.addCallback {
			cancelPlay()
			// Nobody sees that something is about to play, so BACK also does what it always does here.
			back.onBackPressed()
		}
		val job = scope.launch {
			try {
				if (!playbackStarter.play(activity, id, from, shuffle)) fail(R.string.crackflix_play_nothing)
			} catch (error: ApiClientException) {
				Timber.e(error, "Unable to start playback")
				fail(if (Failure.of(error) == Failure.Offline) R.string.crackflix_offline_title else R.string.crackflix_play_failed)
			}
			cancelPlay()
		}
		starting = Start(what, job, onBack)
	}

	/** Forgets about something that was going to play. */
	internal fun cancelPlay() {
		starting?.run {
			job.cancel()
			onBack.remove()
		}
		starting = null
	}

	/**
	 * Changes something about an item and tells the user how it went.
	 *
	 * @param change returns what to say, or null when the server did not accept it.
	 */
	fun change(changes: ItemChanges, onChange: () -> Unit, change: suspend ItemChanges.() -> Int?) {
		scope.launch {
			val message = changes.change()
			if (message == null) return@launch fail(R.string.crackflix_change_failed)
			confirm(strings[message])
			onChange()
		}
	}

	/** Confirms something the user did. */
	fun confirm(message: String) = messages.show(message)

	/** Tells the user that something did not work. */
	fun fail(message: Int) = fail(strings[message])

	fun fail(message: String) = messages.show(message, isFailure = true)

	/** Ends the session on this television and shows the profile picker. The profile stays linked. */
	fun switchProfile() {
		mediaManager.clearAudioQueue()
		sessionRepository.destroyCurrentSession()
		activity.startActivity(ActivityDestinations.startup(activity))
		activity.finishAfterTransition()
	}
}

@Composable
internal fun rememberAppActions(navigator: CrackflixNavigator): AppActions {
	val activity = requireNotNull(LocalActivity.current)
	val back = requireNotNull(LocalOnBackPressedDispatcherOwner.current).onBackPressedDispatcher
	val scope = rememberCoroutineScope()
	val messages = LocalMessageHost.current
	val strings = koinInject<Strings>()
	val navigation = koinInject<NavigationRepository>()
	val playbackStarter = koinInject<PlaybackStarter>()
	val sessionRepository = koinInject<SessionRepository>()
	val mediaManager = koinInject<MediaManager>()
	val actions = remember(activity, back, scope, navigator, messages) {
		AppActions(activity, back, scope, navigator, messages, strings, navigation, playbackStarter, sessionRepository, mediaManager)
	}
	// Whoever has gone somewhere else, in the app or on the television, does not expect a player any more.
	LifecycleStartEffect(actions, navigator.current.id) { onStopOrDispose { actions.cancelPlay() } }
	return actions
}
