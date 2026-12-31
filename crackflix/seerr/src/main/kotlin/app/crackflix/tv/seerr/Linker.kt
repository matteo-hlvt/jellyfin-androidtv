package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.parse.asNode
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val FORBIDDEN = 403
private val clientErrors = 400..499
private val quickConnect = listOf("auth", "jellyfin", "quickconnect")

/** The format Seerr accepts. Anything else could not be used and is not worth sending around. */
private val secretPattern = Regex("[A-Fa-f0-9]{8,128}")

/**
 * Opens a Seerr session for the active profile: Seerr asks Jellyfin for a code, the app approves exactly that code with the active
 * Jellyfin session, and Seerr signs in whoever approved it. That this was the right person is then checked, not assumed.
 */
internal class Linker(
	private val logins: Logins,
	private val sessions: Sessions,
	private val vault: SessionVault,
	private val approver: JellyfinApprover,
) {
	private class Code(val code: Secret, val secret: Secret)

	/** Leaves the function that links from any depth. Every caller up to [link] cleans up on the way. */
	private class Aborted(val reason: LinkFailure) : Exception()

	suspend fun link(login: Login): LinkResult = login.sessionLock.withLock {
		// Two offers can be open at once. When the second one is accepted, the first may have led to a session, which must not be lost.
		login.verified?.let { return LinkResult.Linked(it.account) }
		if (login.http.cookies.hasSession) return LinkResult.Failed(LinkFailure.Other(sessions.notVerified()))

		var mismatch = false
		try {
			step(login, LinkStep.STARTING)
			val code = initiate(login)
			step(login, LinkStep.APPROVING)
			approve(login, code)
			step(login, LinkStep.WAITING)
			awaitApproval(login, code)
			step(login, LinkStep.SIGNING_IN)
			signIn(login, code)
			step(login, LinkStep.CHECKING_ACCOUNT)
			sessions.proveIdentity(login)?.let { failure ->
				mismatch = failure == SeerrFailure.IdentityMismatch
				abort(failure)
			}
			val account = login.verified?.account ?: abort(SeerrFailure.ProfileChanged)
			val isKept = vault.save(login.profile, login.http.cookies.serialize()) { logins.isCurrent(login) }
			if (isKept) login.hasUnkeptSession = false
			logins.ensureCurrent(login)
			LinkResult.Linked(account)
		} catch (aborted: Aborted) {
			LinkResult.Failed(aborted.reason)
		} finally {
			// Also reached when the caller cancels. A session that was opened by then is closed again.
			if (login.verified == null) {
				login.dropSession()
				if (logins.state.value is SeerrState.Linking) {
					sessions.unlinked(login, UnlinkedReason.IDENTITY_MISMATCH.takeIf { mismatch })
				}
			}
		}
	}

	private suspend fun initiate(login: Login): Code {
		val node = answer(login, ApiCall(Method.POST, quickConnect + "initiate")).also {
			if (!it.isSuccess) abort(serverError(it))
		}.json.asNode()
		val code = node?.text("code")
		val secret = node?.text("secret")?.takeIf(secretPattern::matches)
		if (code == null || secret == null) abort(SeerrFailure.UnexpectedAnswer)
		return Code(Secret(code), Secret(secret))
	}

	private suspend fun approve(login: Login, code: Code) {
		val approved = withTimeoutOrNull(approvalTimeout) { appCode { approver.approve(ApprovalRequest(login.profile, code.code)) } }
		logins.ensureCurrent(login)
		if (approved != true) throw Aborted(LinkFailure.NotApproved)
	}

	private suspend fun awaitApproval(login: Login, code: Code) {
		val seen = withTimeoutOrNull(pollTimeout) {
			var failures = 0
			while (true) {
				val check = ApiCall(Method.GET, quickConnect + "check", query = listOf("secret" to code.secret.reveal()))
				val failure = when (val reply = logins.send(login, check)) {
					is Reply.NoAnswer -> sessions.accessLost(login, reply.problem)
					is Reply.Answer -> when {
						reply.isSuccess -> if (reply.json.asNode()?.bool("authenticated") == true) return@withTimeoutOrNull else null
						// Jellyfin has forgotten the code.
						reply.code in clientErrors -> throw Aborted(LinkFailure.TimedOut)
						else -> serverError(reply)
					}
				}
				val gateClosed = failure is SeerrFailure.Access && failure.problem is AccessProblem.GateBlocked
				failures = if (failure == null) 0 else failures + 1
				if (failure != null && (gateClosed || failures >= MAX_POLL_FAILURES)) abort(failure)
				delay(pollInterval)
			}
		}
		if (seen == null) throw Aborted(LinkFailure.TimedOut)
	}

	private suspend fun signIn(login: Login, code: Code) {
		// From here on Seerr may hold a session, whether or not its answer arrives.
		login.hasUnkeptSession = true
		val body = JsonObject(mapOf("secret" to JsonPrimitive(code.secret.reveal())))
		val answer = answer(login, ApiCall(Method.POST, quickConnect + "authenticate", body = body))
		when {
			answer.isSuccess -> if (!login.http.cookies.hasSession) abort(SeerrFailure.UnexpectedAnswer)
			answer.code == FORBIDDEN -> throw Aborted(LinkFailure.AccountNotAllowed)
			answer.code in clientErrors -> throw Aborted(LinkFailure.NotApproved)
			else -> abort(serverError(answer))
		}
	}

	private suspend fun answer(login: Login, call: ApiCall): Reply.Answer = when (val reply = logins.send(login, call)) {
		is Reply.Answer -> reply
		is Reply.NoAnswer -> abort(sessions.accessLost(login, reply.problem))
	}

	private fun step(login: Login, step: LinkStep) {
		logins.ensureCurrent(login)
		logins.publish(login, SeerrState.Linking(login.profile, login.generation, step))
	}

	private fun abort(failure: SeerrFailure): Nothing = throw Aborted(LinkFailure.Other(failure))

	private companion object {
		/** Jellyfin forgets a code after ten minutes. Since the app approves it at once, waiting that long would be pointless. */
		val pollTimeout = 2.minutes
		val pollInterval = 2.seconds
		val approvalTimeout = 30.seconds
		const val MAX_POLL_FAILURES = 5
	}
}
