package app.crackflix.tv.requests.search

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.SeerrState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import java.time.Clock
import java.time.Duration
import java.time.Instant

/**
 * Tells pages of the library whether they can ask the request server for something extra. A no holds for a while, so that not every
 * letter of a search asks again. Use it on the main thread.
 *
 * @param scope outlives the pages. A search that is replaced by the next one must not start the question all over.
 */
internal class QuietRequestAccess(
	private val server: RequestServer,
	private val scope: CoroutineScope,
	private val clock: Clock = Clock.systemUTC(),
) {
	/** One question, for one login. */
	private class Question(val generation: Long, val answer: Deferred<Boolean>)

	private var question: Question? = null

	/** The state in which the server gave no answer, and until when that is taken for granted. Any other state ends the pause. */
	private var pause: Pair<SeerrState, Instant>? = null

	suspend fun isReady(): Boolean {
		val state = server.client?.state?.value as? SeerrState.ForProfile ?: return false
		val isPaused = pause?.let { (paused, end) -> paused == state && clock.instant() < end } == true
		return when {
			isPaused -> false
			state is SeerrState.Linked -> true
			state is SeerrState.NotChecked || state is SeerrState.Checking || state is SeerrState.Unavailable -> ask(state.generation)
			// Only the profile itself can change this, and it does so in the section.
			else -> false
		}
	}

	/** Leaves the server alone for a while, because it cannot be reached. */
	fun pause() {
		val state = server.client?.state?.value ?: return
		pause = state to clock.instant() + PauseLength
	}

	/** Ends a pause, because somebody wants to try again or the server has just answered. */
	fun resume() {
		pause = null
	}

	private suspend fun ask(generation: Long): Boolean {
		val open = question?.takeIf { it.generation == generation && it.answer.isActive }
		val current = open ?: Question(generation, scope.async { server.isReady().also { if (!it) pause() } }).also { question = it }
		return current.answer.await()
	}

	private companion object {
		val PauseLength: Duration = Duration.ofMinutes(3)
	}
}
