package app.crackflix.tv.seerr

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/**
 * Runs code that the app supplies. It may fail in ways this library cannot name, so every exception reads as "nothing".
 *
 * That includes a `CancellationException` of its own, such as an expired `withTimeout`. Passed on, it would look as if the work that
 * waits here had been cancelled. Only a cancellation of that work itself goes through.
 */
@Suppress("TooGenericExceptionCaught")
internal suspend fun <T : Any> appCode(block: suspend () -> T?): T? = try {
	block()
} catch (_: Exception) {
	currentCoroutineContext().ensureActive()
	null
}
