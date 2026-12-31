package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.PrepareResult
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.RefreshResult
import app.crackflix.tv.seerr.RequestConfirmation
import app.crackflix.tv.seerr.RequestDraft
import app.crackflix.tv.seerr.RequestRefusal
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.SubmitResult
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.UnresolvedRequest
import app.crackflix.tv.ui.seerr.detail.RequestFailure
import app.crackflix.tv.ui.seerr.detail.RequestSubmission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * How one request is doing.
 *
 * @property generation of the login that confirmed it. It is nobody else’s business.
 * @property request what the server recorded, once it has.
 * @property needsSection Nothing more can be done here. The section of the request server says why and what to do.
 */
internal data class Attempt(
	val generation: Long,
	val submission: RequestSubmission,
	val request: SeerrRequest? = null,
	val needsSection: Boolean = false,
)

/**
 * Sends requests after they were confirmed, one per press, and finds out what became of those without a clear answer. It outlives the
 * pages: a request on its way goes on when its page is closed, and its outcome becomes a message.
 *
 * It never sends anything again by itself. Use it on the main thread.
 */
internal class RequestSender(
	private val server: RequestServer,
	private val messages: RequestMessages,
	private val words: OutcomeText,
	private val scope: CoroutineScope,
) {
	/**
	 * @property title for messages.
	 * @property isStale The button was pressed in the menu of a login that was over by then.
	 */
	private class Task(val viewer: Viewer, val draft: RequestDraft, val title: String, val isStale: Boolean)

	private val _attempts = MutableStateFlow<Map<TitleKey, Attempt>>(emptyMap())
	val attempts: StateFlow<Map<TitleKey, Attempt>> = _attempts.asStateFlow()

	/** Requests the server gave no clear answer to, with what was asked for. */
	private val open = mutableMapOf<TitleKey, Pair<Task, UnresolvedRequest>>()
	private val watchers = mutableMapOf<Any, TitleKey>()

	/** Titles that were not requested because the login that confirmed it ended first, for when the same profile is back. */
	private val unsent = mutableMapOf<ProfileKey, Set<String>>()

	init {
		server.client?.run { scope.launch { state.collect(::tellUnsent) } }
	}

	/** Says that [page] shows how a request for the title [key] is doing, so there is no need for messages. Null when it no longer does. */
	fun watch(page: Any, key: TitleKey?) {
		if (key == null) watchers -= page else watchers[page] = key
	}

	/** Sends [draft] in the name of [viewer], who has just confirmed it. Does nothing while a request for the title is on its way. */
	fun send(viewer: Viewer, draft: RequestDraft, title: String) {
		val before = _attempts.value[draft.key]
		// Without a clear answer to the last one, only another check is offered.
		if (before?.generation == viewer.generation && before.submission in Unfinished) return
		run(Task(viewer, draft, title, isStale = !isCurrent(viewer)), RequestSubmission.Sending, ::confirm)
	}

	/** Has another look for a request that could not be verified. */
	fun check(viewer: Viewer, key: TitleKey) {
		val (task, request) = open[key] ?: return
		if (task.viewer.generation != viewer.generation || _attempts.value[key]?.submission != RequestSubmission.Unverified) return
		run(task, RequestSubmission.Checking) {
			// The connection may have been lost in the meantime, and with it the state of the client.
			if (isCurrent(task.viewer) && !isLinked) server.isReady()
			lookFor(task, request)
		}
	}

	/** Starts over with an empty menu, unless something is still open. */
	fun forget(key: TitleKey) = _attempts.update { all -> if (all[key]?.submission in Unfinished) all else all - key }

	private fun run(task: Task, submission: RequestSubmission, block: suspend (Task) -> Outcome) {
		// Also drops what earlier logins left behind.
		_attempts.update { all -> all.filterValues { it.generation == server.generation } }
		put(task, Attempt(task.viewer.generation, submission))
		scope.launch { finish(task, block(task)) }
	}

	/** Whoever is signed in by now may be asking for the same title, so what an earlier login still waits for must not get in the way. */
	private fun put(task: Task, attempt: Attempt) {
		if (attempt.generation == server.generation) _attempts.update { it + (task.draft.key to attempt) }
	}

	private fun finish(task: Task, outcome: Outcome) {
		val generation = task.viewer.generation
		if (generation != server.generation) {
			_attempts.update { all -> if (all[task.draft.key]?.generation == generation) all - task.draft.key else all }
			// Whoever pressed the button is here, and should know that nothing happened. What earlier logins sent is not their business.
			if (task.isStale) {
				server.generation?.let { messages.tell(it, words.notSent, isFailure = true) }
			} else if (outcome.isUnsent) {
				unsent[task.viewer.profile] = unsent[task.viewer.profile].orEmpty() + task.title
				tellUnsent(server.client?.state?.value)
			}
			return
		}
		put(task, Attempt(generation, outcome.submission, outcome.request, outcome.needsSection))
		val isWatched = task.draft.key in watchers.values
		val message = outcome.message ?: words.describe(outcome, task.title).takeIf { !isWatched || outcome.request != null }
		if (message != null) messages.tell(generation, message, isFailure = outcome.request == null)
		// Whatever the server objects to, the pages did not know about it.
		val isRefused = (outcome.submission as? RequestSubmission.Failed)?.let { it.reason != RequestFailure.Offline } == true
		if (outcome.request != null || isRefused) server.onChange()
	}

	private fun tellUnsent(state: SeerrState?) {
		if (state !is SeerrState.ForProfile) return
		unsent.remove(state.profile)?.forEach { messages.tell(state.generation, words.signedOut(it), isFailure = true) }
	}

	private suspend fun confirm(task: Task): Outcome {
		val client = server.client ?: return words.changed()
		// The session outlives a lost connection. This does not link anybody.
		if (isCurrent(task.viewer) && !isLinked) server.isReady()
		if (!isCurrent(task.viewer)) return words.notSent()
		return when (val prepared = client.requests.prepare(task.draft)) {
			is PrepareResult.Refused -> refused(task, prepared.reason)
			is PrepareResult.Ready ->
				if (prepared.confirmation.isFor(task.viewer) && isCurrent(task.viewer)) {
					submitted(task, client.requests.submit(prepared.confirmation))
				} else {
					words.notSent()
				}
		}
	}

	private suspend fun submitted(task: Task, result: SubmitResult): Outcome = when (result) {
		is SubmitResult.Created -> Outcome(RequestSubmission.Submitted, result.request)
		is SubmitResult.Refused -> refused(task, result.reason)
		is SubmitResult.Uncertain -> {
			put(task, Attempt(task.viewer.generation, RequestSubmission.Checking))
			// The server may still be working on it.
			delay(SettleTime)
			lookFor(task, result.request)
		}

		SubmitResult.ProfileChangedWhileSending -> words.changed()
		is SubmitResult.WrongOwner -> words.wrongOwner
	}

	/** Looks for [request] and believes that it does not exist only after a second look. */
	private suspend fun lookFor(task: Task, request: UnresolvedRequest): Outcome {
		if (task.viewer.generation != server.generation) return words.changed()
		put(task, Attempt(task.viewer.generation, RequestSubmission.Checking))
		open[task.draft.key] = task to request
		val requests = server.client?.requests ?: return words.changed()
		var found = requests.refresh(request)
		if (found == RefreshResult.DoesNotExist) {
			delay(SettleTime)
			found = requests.refresh(request)
		}
		if (found !is RefreshResult.Unknown && open[task.draft.key]?.first === task) open -= task.draft.key
		return when (found) {
			is RefreshResult.Exists ->
				// What was asked for this time may be something else.
				if (request.draft.seasons == task.draft.seasons) {
					Outcome(RequestSubmission.Submitted, found.request)
				} else {
					words.earlier
				}

			RefreshResult.DoesNotExist -> Outcome(RequestSubmission.NotArrived)
			is RefreshResult.Unknown -> Outcome(RequestSubmission.Unverified)
		}
	}

	private suspend fun refused(task: Task, reason: RequestRefusal): Outcome {
		if (reason is RequestRefusal.Unresolved) return lookFor(task, reason.request)
		if (reason == RequestRefusal.AlreadyRunning) return waitForOther(task)
		// The menu goes by the settings of the server, and only another check tells which ones it has by now.
		if (reason is RequestRefusal.SeriesIncomplete) server.client?.connect()
		return words.refused(reason, task.draft.key.type)
	}

	/** Another request for the title is on its way. Whatever comes of it, this one is not sent any more. */
	private suspend fun waitForOther(task: Task): Outcome {
		repeat(Patience) {
			delay(SettleTime)
			if (!isCurrent(task.viewer)) return words.changed()
			val reason = (server.client?.requests?.prepare(task.draft) as? PrepareResult.Refused)?.reason
			if (reason is RequestRefusal.Unresolved) return lookFor(task, reason.request)
			if (reason != RequestRefusal.AlreadyRunning) return words.failed(RequestFailure.AlreadyRequested)
		}
		return words.failed(RequestFailure.AlreadyRequested)
	}

	private val isLinked: Boolean get() = server.client?.state?.value is SeerrState.Linked

	/** Whether [viewer] is still the one who is signed in, with the same account. */
	private fun isCurrent(viewer: Viewer): Boolean {
		val state = server.client?.state?.value as? SeerrState.ForProfile ?: return false
		return state.generation == viewer.generation && (state !is SeerrState.Linked || state.account.id == viewer.account.id)
	}

	/** The menu named the person and the account. The confirmation has to name the same. */
	private fun RequestConfirmation.isFor(viewer: Viewer) =
		profile == viewer.profile && profileName == viewer.profileName && accountName == viewer.account.displayName

	private companion object {
		val SettleTime = 4.seconds
		const val Patience = 10
		val Unfinished = setOf(RequestSubmission.Sending, RequestSubmission.Checking, RequestSubmission.Unverified)
	}
}
