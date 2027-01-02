package app.crackflix.tv.item

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * A switch that shows what the user wants at once and tells the server afterwards. When it is pressed again meanwhile, the server
 * hears about the last wish once it has answered the one before. Leaving the page does not take a wish back.
 *
 * Use it on the main thread.
 *
 * @param show receives what to show instead of what the server said last. Null when that is right again.
 * @param onDone called when nothing is left to send, with whether the server did what was asked.
 */
class Toggle(
	private val scope: CoroutineScope,
	private val send: suspend (Boolean) -> Boolean,
	private val show: (Boolean?) -> Unit,
	private val onDone: (Boolean) -> Unit,
) {
	private var wanted: Boolean? = null
	private var isSending = false
	private var revision = 0

	fun set(value: Boolean) {
		wanted = value
		revision++
		show(value)
		if (isSending) return
		isSending = true
		scope.launch(start = CoroutineStart.UNDISPATCHED) { withContext(NonCancellable) { sendAll(known = !value) } }
	}

	private suspend fun sendAll(known: Boolean) {
		var accepted = known
		var hasChanged = false
		var hasFailed = false
		while (wanted != accepted && !hasFailed) {
			val value = wanted ?: break
			if (send(value)) {
				accepted = value
				hasChanged = true
			} else {
				hasFailed = wanted != accepted
			}
		}
		// Without a change everything the server said before is still true.
		wanted = accepted.takeIf { hasChanged }
		isSending = false
		revision++
		show(wanted)
		onDone(!hasFailed)
	}

	/** Call it before asking the server for the current state, and [release] with the result when it has answered. */
	fun mark(): Int? = revision.takeIf { !isSending }

	/** The server's answer counts again, unless the user pressed since [mark]. */
	fun release(mark: Int?) {
		if (mark == revision && !isSending) {
			wanted = null
			show(null)
		}
	}
}
