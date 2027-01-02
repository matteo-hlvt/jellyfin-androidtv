package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.parse.Node
import app.crackflix.tv.seerr.parse.asNode
import app.crackflix.tv.seerr.parse.parseStandaloneRequest
import app.crackflix.tv.seerr.parse.requesterOf
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray

private const val ACCEPTED = 202
private const val UNAUTHORIZED = 401
private const val FORBIDDEN = 403
private const val CONFLICT = 409
private const val NOT_FOUND = 404

/** Two drafts with the same target would fight over the same request. */
internal data class WriteTarget(val profile: ProfileKey, val key: TitleKey, val is4k: Boolean)

/** Requests that went out and got no clear answer. Kept across a change of profile, since the same person may come back and ask again. */
internal class UnresolvedRequests {
	private val entries = mutableMapOf<WriteTarget, UnresolvedRequest>()

	operator fun get(target: WriteTarget) = synchronized(entries) { entries[target] }
	fun add(target: WriteTarget, request: UnresolvedRequest) = synchronized(entries) { entries[target] = request }

	/** Crosses out [request] and no other: the person may have asked for more of the same title since. */
	fun resolve(target: WriteTarget, request: UnresolvedRequest) = synchronized(entries) {
		if (entries[target] === request) entries.remove(target)
	}
}

/**
 * The only code that changes anything on Seerr. Each write follows the same order: is this still the login that was asked, does Seerr
 * confirm the account, is it allowed, is it *still* the same login and the same session, send once, and look at whose name is on the
 * result.
 */
internal class RequestWriter(
	private val logins: Logins,
	private val sessions: Sessions,
	private val calls: Calls,
	private val lookup: RequestLookup,
	private val onEvent: (SeerrEvent) -> Unit,
) {
	private val unresolved = UnresolvedRequests()

	fun prepare(draft: RequestDraft): PrepareResult {
		val login = logins.current() ?: return PrepareResult.Refused(SeerrFailure.ProfileChanged)
		val verified = login.verified ?: return PrepareResult.Refused(sessions.notVerified())
		val account = verified.account
		val target = login.target(draft)
		// Read before looking at what is running: a request is noted here while it is still on its way, and that comes first.
		val open = unresolved[target]
		val refusal = when {
			target in login.writes -> RequestRefusal.AlreadyRunning
			open != null -> RequestRefusal.Unresolved(open)
			else -> login.forbids(draft, account)
		}
		if (refusal != null) return PrepareResult.Refused(refusal)
		return PrepareResult.Ready(
			RequestConfirmation(
				draft = draft,
				profile = login.profile,
				profileName = login.active.name,
				accountName = account.displayName,
				autoApproved = account.permissions.isAutoApproved(draft.key.type, draft.is4k),
				verified = verified,
				login = login,
			)
		)
	}

	suspend fun submit(confirmation: RequestConfirmation): SubmitResult {
		if (!confirmation.use.claim()) return SubmitResult.Refused(RequestRefusal.ConfirmationUsed)
		val login = confirmation.login
		if (!logins.isCurrent(login)) return SubmitResult.Refused(RequestRefusal.ConfirmationVoid)
		val target = login.target(confirmation.draft)
		if (!login.writes.start(target)) return SubmitResult.Refused(RequestRefusal.AlreadyRunning)

		val departure = Departure()
		return try {
			val refusal = login.run { unresolved[target]?.let(RequestRefusal::Unresolved) ?: revalidate(login, confirmation) }
			logins.ensureCurrent(login)
			if (refusal != null) {
				SubmitResult.Refused(refusal)
			} else {
				// Once the write has left, nobody stops it any more, and the target stays taken until it is over.
				login.run(mayStop = departure::callOff) {
					try {
						send(login, confirmation, target, departure)
					} finally {
						if (!departure.callOff()) login.writes.finish(target)
					}
				}.also { logins.ensureCurrent(login) }
			}
		} catch (_: LoginEndedException) {
			// Whatever Seerr answered was discarded with the login, so all that can be said is whether anything went out.
			if (departure.callOff()) SubmitResult.Refused(RequestRefusal.ConfirmationVoid) else SubmitResult.ProfileChangedWhileSending
		} finally {
			// What was called off may never have started, so it cannot be left to finish by itself.
			if (departure.callOff()) login.writes.finish(target)
		}
	}

	/**
	 * The account is proven last, so that nothing but the write itself comes after it.
	 *
	 * @return Null if the write may go ahead.
	 */
	@Suppress("ReturnCount")
	private suspend fun revalidate(login: Login, confirmation: RequestConfirmation): RequestRefusal? {
		val draft = confirmation.draft
		sessions.refreshSettings(login)?.let { return it }
		val quota = when (val quotas = quotas(calls, login)) {
			is SeerrResult.Success -> quotas.value.of(draft.key.type)
			is SeerrResult.Failure -> when (val failure = quotas.failure) {
				// Seerr checks the quota itself. Not being told the numbers beforehand is no reason to refuse.
				is SeerrFailure.ServerError, SeerrFailure.NotFound, SeerrFailure.PermissionDenied, SeerrFailure.UnexpectedAnswer -> null
				else -> return failure
			}
		}
		// Seerr itself takes any choice of seasons. Only its own pages keep to the setting.
		if (draft.key.type == MediaType.SERIES && login.settings?.partialRequestsEnabled == false) {
			when (val left = lookup.leftOut(login, draft)) {
				is SeerrResult.Failure -> return left.failure
				is SeerrResult.Success -> if (left.value.isNotEmpty()) return RequestRefusal.SeriesIncomplete(left.value)
			}
		}
		sessions.reproveIdentity(login)?.let { return it }
		val verified = login.verified ?: return sessions.notVerified()
		if (!verified.isSameAs(confirmation.verified)) return RequestRefusal.ConfirmationVoid
		// Whether what is left of the quota is enough is for Seerr to say: it does not count seasons that need no request.
		return login.forbids(draft, verified.account) ?: quota?.takeIf { it.restricted }?.let(RequestRefusal::QuotaExceeded)
	}

	private suspend fun send(login: Login, confirmation: RequestConfirmation, target: WriteTarget, departure: Departure): SubmitResult {
		val draft = confirmation.draft
		val open = UnresolvedRequest(draft, login.profile)
		val call = ApiCall(Method.POST, listOf("request"), body = draft.toJson())
		val reply = logins.sendWhenSettled(login, call) { session ->
			val leaves = sessions.isProven(login, confirmation.verified, session) && departure.leave()
			// Noted before sending and crossed out after a clear answer: whatever happens in between, nobody sends it again unasked.
			if (leaves) unresolved.add(target, open)
			leaves
		}
		val result = when (reply) {
			null -> {
				logins.ensureCurrent(login)
				return SubmitResult.Refused(if (login.verified == null) sessions.notVerified() else RequestRefusal.ConfirmationVoid)
			}

			is Reply.NoAnswer -> {
				val failure = sessions.accessLost(login, reply.problem)
				if (reply.maybeProcessed) SubmitResult.Uncertain(open) else SubmitResult.Refused(failure)
			}

			is Reply.Answer -> when {
				reply.code == ACCEPTED -> SubmitResult.Refused(RequestRefusal.NothingToRequest)
				reply.isSuccess -> created(login, confirmation, reply.json.asNode()) ?: SubmitResult.Uncertain(open)
				else -> SubmitResult.Refused(refusal(login, confirmation.draft, reply))
			}
		}
		if (result !is SubmitResult.Uncertain) unresolved.resolve(target, open)
		return result
	}

	/** @return Null if it cannot be found out whose request this is. */
	private suspend fun created(login: Login, confirmation: RequestConfirmation, answer: Node?): SubmitResult? {
		val id = answer?.int("id") ?: return null
		val request = if (requesterOf(answer) != null) answer else (lookUp(login, id) as? Outcome.Ok)?.node
		val owner = request?.let(::requesterOf) ?: return null
		if (owner != confirmation.verified.account.id) {
			onEvent(SeerrEvent.OwnershipViolation(id))
			sessions.disown(login, confirmation.verified)
			return SubmitResult.WrongOwner(id)
		}
		return parseStandaloneRequest(request)?.let { parsed ->
			SubmitResult.Created(if (parsed.title == null) parsed.copy(title = confirmation.draft.key) else parsed)
		}
	}

	private suspend fun refusal(login: Login, draft: RequestDraft, answer: Reply.Answer): RequestRefusal {
		val words = answer.json.asNode()?.text("message").orEmpty()
		return when (answer.code) {
			CONFLICT -> RequestRefusal.AlreadyRequested
			// Seerr uses one code for all of these and tells them apart by its wording only.
			FORBIDDEN -> when {
				words.contains("quota", ignoreCase = true) ->
					RequestRefusal.QuotaExceeded(quotas(calls, login).getOrNull()?.of(draft.key.type))

				words.contains("blocklisted", ignoreCase = true) -> RequestRefusal.Blocklisted
				words.contains("csrf", ignoreCase = true) -> serverError(answer)
				else -> sessions.refused(login, answer).let { if (it == SeerrFailure.PermissionDenied) RequestRefusal.NotPermitted else it }
			}

			else -> sessions.refused(login, answer)
		}
	}

	suspend fun refresh(request: UnresolvedRequest): RefreshResult {
		val result = calls.perform { login ->
			if (login.profile != request.profile) return@perform SeerrResult.Failure(SeerrFailure.ProfileChanged)
			when (val found = lookup.find(login, request.draft)) {
				is SeerrResult.Failure -> SeerrResult.Success(RefreshResult.Unknown(found.failure))
				is SeerrResult.Success -> {
					logins.ensureCurrent(login)
					unresolved.resolve(login.target(request.draft), request)
					SeerrResult.Success(found.value?.let(RefreshResult::Exists) ?: RefreshResult.DoesNotExist)
				}
			}
		}
		return when (result) {
			is SeerrResult.Success -> result.value
			is SeerrResult.Failure -> RefreshResult.Unknown(result.failure)
		}
	}

	suspend fun cancel(requestId: Int): CancelResult {
		val login = logins.current() ?: return CancelResult.Failed(SeerrFailure.ProfileChanged)
		if (!login.writes.start(requestId)) return CancelResult.AlreadyRunning
		return try {
			login.run { cancel(login, requestId) }.also { logins.ensureCurrent(login) }
		} catch (_: LoginEndedException) {
			CancelResult.Failed(SeerrFailure.ProfileChanged)
		} finally {
			login.writes.finish(requestId)
		}
	}

	private suspend fun cancel(login: Login, requestId: Int): CancelResult {
		sessions.reproveIdentity(login)?.let { return CancelResult.Failed(it) }
		val verified = login.verified ?: return CancelResult.Failed(sessions.notVerified())
		val request = when (val outcome = lookUp(login, requestId)) {
			is Outcome.Ok -> outcome.node
			is Outcome.Failed -> return when (outcome.failure) {
				SeerrFailure.NotFound -> CancelResult.NotFound
				// The session was just proven, so this is Seerr guarding a request of somebody else.
				SeerrFailure.PermissionDenied -> CancelResult.NotOwned
				else -> CancelResult.Failed(outcome.failure)
			}
		}
		// Seerr lets managers delete anything. Here, everybody deletes their own requests only.
		if (request == null || requesterOf(request) != verified.account.id) return CancelResult.NotOwned
		if (parseStandaloneRequest(request)?.cancellable != true) return CancelResult.NotPending

		val call = ApiCall(Method.DELETE, listOf("request", requestId.toString()))
		val reply = logins.sendWhenSettled(login, call) { session -> sessions.isProven(login, verified, session) }
		logins.ensureCurrent(login)
		return when (reply) {
			null -> CancelResult.Failed(sessions.notVerified())
			is Reply.NoAnswer -> {
				val failure = sessions.accessLost(login, reply.problem)
				if (reply.maybeProcessed) CancelResult.Uncertain else CancelResult.Failed(failure)
			}

			is Reply.Answer -> when {
				reply.isSuccess -> CancelResult.Cancelled
				reply.code == NOT_FOUND -> CancelResult.NotFound
				// Approved in the moment between the check and the call.
				reply.code == UNAUTHORIZED -> CancelResult.NotPending
				else -> CancelResult.Failed(sessions.refused(login, reply))
			}
		}
	}

	private suspend fun lookUp(login: Login, requestId: Int): Outcome =
		sessions.call(login, ApiCall(Method.GET, listOf("request", requestId.toString())))

	private fun Login.target(draft: RequestDraft) = WriteTarget(profile, draft.key, draft.is4k)

	private fun Login.forbids(draft: RequestDraft, account: SeerrAccount): RequestRefusal? = when {
		draft.is4k && settings?.is4kEnabled(draft.key.type) == false -> RequestRefusal.No4k
		!account.permissions.mayRequest(draft.key.type, draft.is4k) -> RequestRefusal.NotPermitted
		// Seerr itself would let this pass.
		draft.service != null && !account.permissions.mayChooseService -> RequestRefusal.NotPermitted
		else -> null
	}
}

/** `is4k` is always written out: without it Seerr does not find an existing request for the same title. */
internal fun RequestDraft.toJson(): JsonObject = buildJsonObject {
	put("mediaType", key.type.wire)
	put("mediaId", key.tmdbId)
	put("is4k", is4k)
	if (key.type == MediaType.SERIES) putJsonArray("seasons") { seasons.forEach { add(it) } }
	service?.let { choice ->
		put("serverId", choice.serverId)
		choice.profileId?.let { put("profileId", it) }
		choice.rootFolder?.let { put("rootFolder", it) }
	}
}
