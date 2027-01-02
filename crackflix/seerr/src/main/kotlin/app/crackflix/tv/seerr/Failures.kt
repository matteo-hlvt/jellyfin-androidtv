package app.crackflix.tv.seerr

/** The outcome of a read. Failures are values; only cancellation of the caller is thrown. */
sealed interface SeerrResult<out T> {
	data class Success<out T>(val value: T) : SeerrResult<T>
	data class Failure(val failure: SeerrFailure) : SeerrResult<Nothing>
}

fun <T> SeerrResult<T>.getOrNull(): T? = (this as? SeerrResult.Success)?.value

/** Why Seerr cannot be used from here at all, whoever is signed in. */
sealed interface AccessProblem {
	/** The sign-in gate in front of Seerr did not let the TV through. Recovery: sign in at the gate again. */
	data class GateBlocked(val answer: GateAnswer) : AccessProblem

	/** No connection, most likely because the TV is not on the home network. */
	data class Unreachable(val reason: UnreachableReason) : AccessProblem

	/** The gate or Seerr answered, but with a server error. */
	data class Down(val code: Int) : AccessProblem

	/** Something else answers at this address. */
	data object NotSeerr : AccessProblem

	/** Seerr runs but its setup was never finished. */
	data object NotSetUp : AccessProblem

	/** This Seerr signs people in with Plex or Emby, so its accounts cannot be matched to Jellyfin profiles. */
	data object NotJellyfin : AccessProblem
}

/** How the gate made itself known. */
enum class GateAnswer { UNAUTHORIZED, REDIRECT, SIGN_IN_PAGE }

enum class UnreachableReason { DNS, CONNECTION, TLS, TIMEOUT }

/** Why an operation of the active profile failed. Each case calls for another recovery. */
sealed interface SeerrFailure : RequestRefusal {
	data class Access(val problem: AccessProblem) : SeerrFailure

	/** Another profile is active now, or nobody. Whatever the server answered was discarded. */
	data object ProfileChanged : SeerrFailure

	/** The profile has no verified Seerr session. Recovery: [SeerrClient.connect], then link. */
	data object NotLinked : SeerrFailure

	/** Seerr ended the session. Recovery: link again. */
	data object SessionExpired : SeerrFailure

	/** The session answered for somebody else, or for nobody in particular. It was destroyed. */
	data object IdentityMismatch : SeerrFailure

	/** The session is fine, the account may just not do this. */
	data object PermissionDenied : SeerrFailure

	/**
	 * Seerr knows no such request or service. Never the answer for a movie, series, season or person: when TMDB does not have it,
	 * Seerr reports a [ServerError] with code 500, as it does when TMDB cannot be reached.
	 */
	data object NotFound : SeerrFailure

	/** @property message Seerr's own words if they are safe to show, otherwise null. */
	data class ServerError(val code: Int, val message: String?) : SeerrFailure

	/** Seerr answered with success but in a form this version does not understand. */
	data object UnexpectedAnswer : SeerrFailure
}

private const val MAX_MESSAGE_LENGTH = 200
private val unsafeMessage = Regex("""https?:|[a-z]+://|api.?key|token|secret|cookie|password|[0-9a-f]{16,}""", RegexOption.IGNORE_CASE)

/** Seerr passes on messages of other services, which may contain addresses with keys. Anything suspicious is dropped as a whole. */
internal fun safeMessage(message: String?): String? = message
	?.trim()
	?.takeIf { it.isNotEmpty() && it.length <= MAX_MESSAGE_LENGTH && !unsafeMessage.containsMatchIn(it) }
