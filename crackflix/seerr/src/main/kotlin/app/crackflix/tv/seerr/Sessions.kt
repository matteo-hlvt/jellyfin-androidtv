package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.parse.Node
import app.crackflix.tv.seerr.parse.asNode
import app.crackflix.tv.seerr.parse.parseIdentity
import app.crackflix.tv.seerr.parse.parseSettings
import kotlinx.coroutines.sync.withLock

private const val FORBIDDEN = 403
private const val UNAUTHORIZED = 401
private const val NOT_FOUND = 404

private sealed interface ProbeResult {
	class Reachable(val settings: SeerrSettings) : ProbeResult
	class Blocked(val problem: AccessProblem) : ProbeResult
}

/** Works out from the answer to `/settings/public` who is there. */
private fun probeResult(reply: Reply): ProbeResult {
	val problem = when (reply) {
		is Reply.NoAnswer -> reply.problem
		is Reply.Answer -> {
			val settings = reply.json.asNode()?.takeIf { reply.isSuccess }?.let(::parseSettings)
			when {
				reply.code >= 500 -> AccessProblem.Down(reply.code)
				settings == null -> AccessProblem.NotSeerr
				settings.initialized == false || settings.mediaServerType == MediaServerType.NOT_CONFIGURED -> AccessProblem.NotSetUp
				settings.mediaServerType == MediaServerType.PLEX || settings.mediaServerType == MediaServerType.EMBY ->
					AccessProblem.NotJellyfin

				else -> return ProbeResult.Reachable(settings)
			}
		}
	}
	return ProbeResult.Blocked(problem)
}

/** The answer to one authenticated call: JSON, or a failure that was already acted upon. */
internal sealed interface Outcome {
	/**
	 * @property account The one that asked. The answer has to be read with its eyes.
	 * @property node Null when the body was not an object, for example a plain list.
	 */
	class Ok(val answer: Reply.Answer, val account: SeerrAccount) : Outcome {
		val node: Node? get() = answer.json.asNode()
	}

	class Failed(val failure: SeerrFailure) : Outcome
}

/** Proves and re-proves that the session of a login belongs to its profile, and draws the consequences when it does not. */
internal class Sessions(
	private val logins: Logins,
	private val vault: SessionVault,
	private val onEvent: (SeerrEvent) -> Unit,
) {
	/** Checks access, restores a stored session and proves it. Ends in the state the login is in afterwards. */
	suspend fun connect(login: Login): SeerrState = login.sessionLock.withLock {
		if (login.isPaired) {
			if (login.verified == null) logins.publish(login, SeerrState.Checking(login.profile, login.generation))
			try {
				check(login)
			} finally {
				// Only left over if the caller gave up in the middle.
				if (logins.state.value is SeerrState.Checking) {
					logins.publish(login, SeerrState.NotChecked(login.profile, login.generation))
				}
			}
		}
		logins.state.value
	}

	private suspend fun check(login: Login) {
		val settings = when (val probe = probe(login)) {
			is ProbeResult.Blocked -> return unavailable(login, probe.problem)
			is ProbeResult.Reachable -> probe.settings
		}
		login.settings = settings
		if (!login.http.cookies.hasSession) login.http.cookies.restore(vault.load(login.profile))
		logins.ensureCurrent(login)
		if (!login.http.cookies.hasSession) return unlinked(login, reason = null)

		when (val failure = proveIdentity(login)) {
			null, SeerrFailure.SessionExpired, SeerrFailure.IdentityMismatch -> Unit
			is SeerrFailure.Access -> unavailable(login, failure.problem)
			is SeerrFailure.ServerError -> unavailable(login, AccessProblem.Down(failure.code))
			else -> unavailable(login, AccessProblem.NotSeerr)
		}
	}

	/**
	 * Asks Seerr who the session belongs to. Only a match makes the login verified; a session of anybody else is destroyed.
	 * The caller holds [Login.sessionLock].
	 *
	 * @return Null on success.
	 */
	suspend fun proveIdentity(login: Login): SeerrFailure? {
		if (!login.http.cookies.hasSession) return SeerrFailure.NotLinked
		val session = login.http.cookies.session
		return when (val reply = logins.send(login, ApiCall(Method.GET, listOf("auth", "me")))) {
			is Reply.NoAnswer -> accessLost(login, reply.problem)
			is Reply.Answer -> when {
				reply.code == FORBIDDEN || reply.code == UNAUTHORIZED -> destroy(login, UnlinkedReason.SESSION_EXPIRED)
				!reply.isSuccess -> serverError(reply)
				else -> compare(login, session, reply)
			}
		}
	}

	private suspend fun compare(login: Login, session: Long, answer: Reply.Answer): SeerrFailure? {
		val identity = answer.json.asNode()?.let(::parseIdentity)
		if (identity?.jellyfinUserId != login.profile.userId) {
			onEvent(SeerrEvent.IdentityRejected("auth/me"))
			return destroy(login, UnlinkedReason.IDENTITY_MISMATCH)
		}
		login.verified = Login.Verified(identity.account, session)
		showLinked(login, identity.account)
		return null
	}

	/** Runs [proveIdentity] for a caller that does not hold the lock. */
	suspend fun reproveIdentity(login: Login): SeerrFailure? = login.sessionLock.withLock {
		if (login.verified == null) notVerified() else proveIdentity(login)
	}

	/**
	 * Whether a call that carries [session] goes out in the name [verified] stands for: the profile is still active, nothing has cast
	 * doubt on the account since, and this is the very session `/auth/me` was asked about.
	 */
	fun isProven(login: Login, verified: Login.Verified, session: Long): Boolean =
		session == verified.session && verified.isSameAs(login.verified) && logins.isCurrent(login)

	/** Sends a call of the verified account. No call leaves with a session that nobody has proven. */
	suspend fun call(login: Login, call: ApiCall): Outcome {
		val verified = login.verified ?: return Outcome.Failed(notVerified())
		val reply = login.http.sendIf(call) { session -> isProven(login, verified, session) }
		logins.ensureCurrent(login)
		return when (reply) {
			null -> Outcome.Failed(notVerified())
			is Reply.NoAnswer -> Outcome.Failed(accessLost(login, reply.problem))
			is Reply.Answer -> if (reply.isSuccess) Outcome.Ok(reply, verified.account) else Outcome.Failed(refused(login, reply))
		}
	}

	/** Reads the public settings again, because what they allow may have changed since [connect]. */
	suspend fun refreshSettings(login: Login): SeerrFailure? {
		return when (val probe = probe(login)) {
			is ProbeResult.Blocked -> accessLost(login, probe.problem)
			is ProbeResult.Reachable -> {
				login.settings = probe.settings
				null
			}
		}
	}

	private suspend fun probe(login: Login) = probeResult(logins.send(login, ApiCall(Method.GET, listOf("settings", "public"))))

	/** Seerr says 403 both to a stranger and to an account without the permission. Only `/auth/me` tells which it was. */
	suspend fun refused(login: Login, answer: Reply.Answer): SeerrFailure = when (answer.code) {
		FORBIDDEN, UNAUTHORIZED -> reproveIdentity(login) ?: SeerrFailure.PermissionDenied
		NOT_FOUND -> SeerrFailure.NotFound
		else -> serverError(answer)
	}

	fun accessLost(login: Login, problem: AccessProblem): SeerrFailure {
		// A closed gate stays closed until somebody signs in there. Everything else may be over with the next call.
		if (problem is AccessProblem.GateBlocked) unavailable(login, problem)
		return SeerrFailure.Access(problem)
	}

	/** Destroys the session behind [verified] after it did something in another name. If another one has replaced it, that one stays. */
	suspend fun disown(login: Login, verified: Login.Verified) {
		val isThere = { login.http.cookies.session == verified.session }
		if (isThere()) login.sessionLock.withLock { if (isThere()) destroy(login, UnlinkedReason.IDENTITY_MISMATCH) }
	}

	/** Ends a session that is over or not the right one, here and in the store. The caller holds [Login.sessionLock]. */
	private suspend fun destroy(login: Login, reason: UnlinkedReason): SeerrFailure {
		login.dropSession()
		vault.remove(login.profile)
		logins.ensureCurrent(login)
		unlinked(login, reason)
		return when (reason) {
			UnlinkedReason.SESSION_EXPIRED -> SeerrFailure.SessionExpired
			UnlinkedReason.IDENTITY_MISMATCH -> SeerrFailure.IdentityMismatch
		}
	}

	fun unlinked(login: Login, reason: UnlinkedReason?) {
		val settings = login.settings ?: return
		logins.publish(login, SeerrState.NotLinked(login.profile, login.generation, settings, reason))
	}

	/** Keeps the cookies: Seerr's session may well outlive the one of the gate. It has to be proven again, though. */
	fun unavailable(login: Login, problem: AccessProblem) {
		login.verified = null
		logins.publish(login, SeerrState.Unavailable(login.profile, login.generation, problem))
	}

	private fun showLinked(login: Login, account: SeerrAccount) {
		val settings = login.settings ?: return
		logins.publish(login, SeerrState.Linked(login.profile, login.generation, account, settings))
	}

	/** Why there is no verified account at the moment. */
	fun notVerified(): SeerrFailure = when (val state = logins.state.value) {
		is SeerrState.Unavailable -> SeerrFailure.Access(state.problem)
		SeerrState.NoProfile -> SeerrFailure.ProfileChanged
		is SeerrState.NotLinked -> when (state.reason) {
			UnlinkedReason.SESSION_EXPIRED -> SeerrFailure.SessionExpired
			UnlinkedReason.IDENTITY_MISMATCH -> SeerrFailure.IdentityMismatch
			null -> SeerrFailure.NotLinked
		}

		else -> SeerrFailure.NotLinked
	}
}

internal fun serverError(answer: Reply.Answer): SeerrFailure.ServerError {
	val body = answer.json.asNode()
	return SeerrFailure.ServerError(answer.code, safeMessage(body?.text("message") ?: body?.text("error")))
}
