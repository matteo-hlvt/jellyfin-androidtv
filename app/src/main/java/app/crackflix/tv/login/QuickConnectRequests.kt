package app.crackflix.tv.login

import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.exception.InvalidStatusException
import org.jellyfin.sdk.model.api.QuickConnectResult
import timber.log.Timber
import java.net.HttpURLConnection
import java.time.Clock
import java.time.Instant
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlin.time.toJavaDuration

/** How far signing in with Quick Connect has come. */
sealed interface QuickConnectProgress {
	/** Waiting for the user to approve [code], which works until [expiresAt]. */
	data class Pending(val code: String, val expiresAt: Instant) : QuickConnectProgress

	/** The server did not answer. It is asked again, so another state follows. */
	data object Unreachable : QuickConnectProgress

	/** The server has Quick Connect turned off. Nothing follows. */
	data object Unavailable : QuickConnectProgress

	/** The user approved the code. [secret] signs in as that user, once. Nothing follows. */
	class Approved(val secret: String) : QuickConnectProgress
}

/**
 * Requests Quick Connect codes from one server until the user approves one. A code that expires is replaced by a new one. Collecting
 * starts with a new code, and cancelling the collection stops all communication.
 */
class QuickConnectRequests(
	private val initiate: suspend () -> QuickConnectResult,
	private val check: suspend (secret: String) -> QuickConnectResult,
	private val clock: Clock = Clock.systemUTC(),
	/** Televisions correct their clock some time after they start, so it cannot decide when a code has expired. */
	private val timeSource: TimeSource = TimeSource.Monotonic,
) {
	private enum class Outcome { Approved, Expired, Disabled }

	val progress: Flow<QuickConnectProgress> = flow {
		while (true) {
			val request = try {
				initiate()
			} catch (error: ApiClientException) {
				if (error.isRefusal) return@flow emit(QuickConnectProgress.Unavailable)
				Timber.w(error, "Unable to request a Quick Connect code")
				emit(QuickConnectProgress.Unreachable)
				delay(RetryInterval)
				continue
			}

			emit(QuickConnectProgress.Pending(request.code, clock.instant() + Lifetime.toJavaDuration()))
			when (awaitOutcome(request.secret, expiry = timeSource.markNow() + Lifetime)) {
				Outcome.Approved -> return@flow emit(QuickConnectProgress.Approved(request.secret))
				Outcome.Disabled -> return@flow emit(QuickConnectProgress.Unavailable)
				Outcome.Expired -> Timber.i("Replacing an expired Quick Connect code")
			}
		}
	}

	private suspend fun awaitOutcome(secret: String, expiry: TimeMark): Outcome {
		while (true) {
			val remaining = -expiry.elapsedNow()
			if (!remaining.isPositive()) return Outcome.Expired
			delay(minOf(PollInterval, remaining))
			try {
				if (check(secret).authenticated) return Outcome.Approved
			} catch (error: ApiClientException) {
				when {
					error.isRefusal -> return Outcome.Disabled
					// The server forgot the request: it expired there, or the server was restarted.
					error is InvalidStatusException && error.status == HttpURLConnection.HTTP_NOT_FOUND -> return Outcome.Expired
					// The code stays valid while the network is away for a moment.
					else -> Timber.w(error, "Unable to check a Quick Connect code")
				}
			}
		}
	}

	private val ApiClientException.isRefusal get() = this is InvalidStatusException && status == HttpURLConnection.HTTP_UNAUTHORIZED

	companion object {
		/** How long the server accepts a code. It does not say so in its answer. */
		val Lifetime = 10.minutes

		private val PollInterval = 5.seconds
		private val RetryInterval = 5.seconds
	}
}
