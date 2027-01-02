package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestProblem
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.requestProblem
import app.crackflix.tv.seerr.CancelResult
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.RequestDraft
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.seerr.detail.Cancellation
import app.crackflix.tv.ui.seerr.detail.RequestFailure
import app.crackflix.tv.ui.seerr.detail.RequestSubmission
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R

/**
 * Asking for the title of a page, and taking that back. The request itself is in the hands of the [sender], which goes on when the
 * page is closed.
 *
 * @param onNoAccess Called when this profile cannot use the server any more.
 */
@Suppress("LongParameterList")
internal class TitleRequests(
	private val key: TitleKey,
	private val store: TitleStore,
	private val loader: TitleLoader,
	private val services: ServicePicker,
	private val menus: RequestMenuMapper,
	private val progress: RequestProgressMapper,
	private val server: RequestServer,
	private val sender: RequestSender,
	private val messages: RequestMessages,
	private val strings: Strings,
	private val scope: CoroutineScope,
	private val onNoAccess: () -> Unit,
) {
	/** The last attempt whose end is part of the page. One that ended before the page was opened is in the details already. */
	private var settled: Attempt? = sender.attempts.value[key]
	private var isVisible = false
	private var hasDialog = false

	init {
		sender.attempts.onEach { showAttempt() }.launchIn(scope)
		// A request can be on its way already when the page opens.
		store.data.map { it.viewer?.generation }.distinctUntilChanged().onEach { showAttempt() }.launchIn(scope)
	}

	fun onVisible(visible: Boolean) {
		isVisible = visible
		watch()
	}

	/** While a dialog tells how the request is doing, nothing else has to. */
	fun onDialog(isOpen: Boolean) {
		hasDialog = isOpen
		if (!isOpen) change { it.copy(asking = null) }
		watch()
	}

	private fun watch() = sender.watch(this, key.takeIf { isVisible && hasDialog })

	/** The menu has opened. From now on it belongs to the person and the account it names. */
	fun onMenu() {
		sender.forget(key)
		change { it.copy(asking = it.viewer, submission = submission(it)) }
		scope.launch { loader.loadQuota() }
		if (store.data.value.asking?.account?.permissions?.mayChooseService == true) services.load()
	}

	/** Sends what was confirmed in the open menu. */
	fun onRequest(seasons: Set<String>) {
		val data = store.data.value
		val viewer = data.asking ?: return
		val details = data.details ?: return
		val service = data.services?.choice
		if (key.type == MediaType.MOVIE) {
			sender.send(viewer, RequestDraft.movie(key.tmdbId, service = service), details.title)
		} else {
			val open = menus.requestable(data).map { it.number }
			val isWhole = data.settings?.partialRequestsEnabled == false
			val chosen = open.filterTo(LinkedHashSet()) { isWhole || it.toString() in seasons }
			// Somebody else was faster.
			if (chosen.isEmpty()) return change { it.copy(submission = RequestSubmission.Failed(RequestFailure.AlreadyRequested)) }
			sender.send(viewer, RequestDraft.series(key.tmdbId, chosen, service = service), details.title)
		}
		showAttempt()
	}

	fun onCheck() {
		store.data.value.viewer?.let { sender.check(it, key) }
		showAttempt()
	}

	private fun submission(data: TitleData): RequestSubmission =
		sender.attempts.value[key]?.takeIf { it.generation == data.viewer?.generation }?.submission ?: RequestSubmission.Idle

	/** Takes over how the request is doing, together with what that means for the page. */
	fun showAttempt() {
		val attempt = sender.attempts.value[key]
		val isNew = attempt != settled
		settled = attempt
		val generation = store.data.value.viewer?.generation ?: return
		if (attempt != null && attempt.generation != generation) return
		if (isNew && attempt?.request != null) {
			store.correct(generation, { it.withRequest(attempt.request) }) { it.copy(request = null, submission = submission(it)) }
		} else {
			change { it.copy(submission = submission(it)) }
		}
		if (isNew && attempt?.needsSection == true) onNoAccess()
	}

	/** Takes back the own request on the page. The confirmation was given in the status sheet. */
	fun onCancel() {
		val data = store.data.value
		val viewer = data.viewer ?: return
		val request = progress.own(data)?.takeIf { it.cancellable } ?: return
		val title = data.details?.title ?: return
		if (data.cancellation == Cancellation.Sending) return
		change { it.copy(cancellation = Cancellation.Sending) }
		scope.launch {
			// The server is asked to finish it even if the page closes.
			withContext(NonCancellable) {
				val result = server.client?.requests?.cancel(request.id) ?: return@withContext
				finishCancelling(viewer, request.id, title, result)
			}
		}
	}

	private suspend fun finishCancelling(viewer: Viewer, id: Int, title: String, result: CancelResult) {
		// The page belongs to somebody else by now.
		if (viewer.generation != server.generation) return
		val isGone = when (result) {
			CancelResult.Cancelled, CancelResult.NotFound -> true
			// Another page is on it, which says how that ends.
			CancelResult.AlreadyRunning -> return store.update(viewer.generation) { it.copy(cancellation = Cancellation.Idle) }
			CancelResult.Uncertain -> {
				loader.refresh()
				store.data.value.library?.ownRequests?.none { it.id == id } == true
			}

			else -> false
		}
		if (isGone) {
			store.correct(viewer.generation, { it.withoutRequest(id) }) { it.copy(cancellation = Cancellation.Idle) }
			messages.tell(viewer.generation, strings[R.string.crackflix_request_title_cancelled, title])
			return server.onChange()
		}
		if ((result as? CancelResult.Failed)?.failure?.requestProblem == RequestProblem.NoAccess) {
			messages.tell(viewer.generation, strings[R.string.crackflix_request_title_cancel_failed, title], isFailure = true)
			change { it.copy(cancellation = Cancellation.Idle) }
			return onNoAccess()
		}
		val reason = reasonOf(result)
		// What the page says about the request has to be right before anything else is offered.
		if (result == CancelResult.NotPending || result == CancelResult.NotOwned) loader.refresh()
		store.update(viewer.generation) { it.copy(cancellation = Cancellation.Failed(reason)) }
		if (!isVisible || !hasDialog) {
			messages.tell(viewer.generation, reason ?: strings[R.string.crackflix_request_title_cancel_failed, title], isFailure = true)
		}
		if (result == CancelResult.NotPending) server.onChange()
	}

	/** Null when there is nothing more to say than that it did not work. */
	private fun reasonOf(result: CancelResult): String? = when (result) {
		CancelResult.NotPending -> strings[R.string.crackflix_request_title_cancel_late]
		CancelResult.NotOwned -> strings[R.string.crackflix_request_title_cancel_foreign]
		is CancelResult.Failed ->
			strings[R.string.crackflix_request_title_cancel_offline].takeIf { result.failure.requestProblem == RequestProblem.Offline }

		else -> null
	}

	private fun change(change: (TitleData) -> TitleData) {
		store.data.value.viewer?.let { store.update(it.generation, change) }
	}
}
