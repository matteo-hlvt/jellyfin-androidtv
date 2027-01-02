package app.crackflix.tv.library

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.seconds

/**
 * Asks again for a part of a list that failed, so nobody has to scroll for it to arrive once the server answers again. It gives up after
 * a few times. Use it on the main thread.
 */
class Retry(private val scope: CoroutineScope, private val again: () -> Unit) {
	private var waiting: Job? = null
	private var count = 0

	/** Starts over, because somebody looks at that part. */
	fun reset() {
		count = 0
	}

	fun later() {
		waiting?.cancel()
		if (count == MaxRetries) return
		waiting = scope.launch {
			delay(FirstRetry * (1 shl count++))
			again()
		}
	}

	private companion object {
		/** Each wait is twice as long as the one before, which makes about two minutes in total. */
		const val MaxRetries = 6
		val FirstRetry = 2.seconds
	}
}
