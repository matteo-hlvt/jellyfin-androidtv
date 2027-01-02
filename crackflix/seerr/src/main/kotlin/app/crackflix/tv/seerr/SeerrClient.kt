package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.http.Reply
import app.crackflix.tv.seerr.http.SeerrHttp
import app.crackflix.tv.seerr.parse.asNode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/**
 * Talks to one Seerr on behalf of the Jellyfin profile that is active on this TV, and only ever in its name.
 *
 * The client follows [profiles] by itself. When the profile changes, everything of the previous one ends: calls are cancelled, open
 * confirmations and offers become void, answers that still arrive are discarded. One instance serves the whole app. All functions may
 * be called from any thread; blocking work runs on [dispatcher].
 *
 * The usual order is [connect], and if that ends in [SeerrState.NotLinked], [offerLink], the person's yes, [link].
 *
 * @param profiles The active Jellyfin profile. It must change before a new profile can do anything on screen.
 * @param gate Supplies what the sign-in gate in front of Seerr wants to see, if this TV has it.
 * @param onEvent For diagnostics. It gets no secrets, is called on any thread and must return quickly.
 */
class SeerrClient(
	private val config: SeerrConfig,
	profiles: StateFlow<ActiveProfile?>,
	sessionStore: SessionStore,
	approver: JellyfinApprover,
	private val gate: GateCredentialSource = GateCredentialSource.None,
	private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
	onEvent: (SeerrEvent) -> Unit = {},
) : AutoCloseable {
	private val report: (SeerrEvent) -> Unit = { event -> runCatching { onEvent(event) } }
	private val scope = CoroutineScope(SupervisorJob() + dispatcher)
	private val vault = SessionVault(sessionStore, config.origin)
	private val logins = Logins(profiles, normaliseServerId(config.jellyfinServerId), scope, ::http, ::endOnServer)
	private val sessions = Sessions(logins, vault, report)
	private val linker = Linker(logins, sessions, vault, approver)
	private val calls = Calls(logins, sessions)
	private val details = Details(calls, config.language, config.country)

	/** Where the active profile stands. Nothing is published for a profile that is no longer active. */
	val state: StateFlow<SeerrState>
		get() {
			logins.current()
			return logins.state
		}

	val catalog = SeerrCatalog(calls, details, config)
	val requests = SeerrRequests(calls, RequestWriter(logins, sessions, calls, RequestLookup(details), report), report, config.language)

	val origin: SeerrOrigin get() = config.origin

	/** Some servers only publish the version in /status. This optional read must not change the link state. */
	suspend fun serverVersion(): String? {
		val login = logins.current()?.takeIf { it.isPaired } ?: return null
		login.settings?.version?.let { return it }
		return try {
			login.run {
				val reply = logins.send(login, ApiCall(Method.GET, listOf("status")))
				if (reply is Reply.Answer && reply.isSuccess) reply.json.asNode()?.text("version") else null
			}
		} catch (_: LoginEndedException) {
			null
		}
	}

	/**
	 * Checks whether Seerr can be reached and whether the active profile already has a session, and proves that it is the right one.
	 * Call it when the profile opens a page that needs Seerr, and for "Check again". The outcome is the new [state].
	 */
	suspend fun connect(): SeerrState {
		val login = logins.current() ?: return state.value
		return try {
			login.run { sessions.connect(login) }
		} catch (_: LoginEndedException) {
			state.value
		}
	}

	/** The question to ask before linking, or null if the active profile is not in [SeerrState.NotLinked]. */
	fun offerLink(): LinkOffer? {
		val login = logins.current() ?: return null
		val open = state.value as? SeerrState.NotLinked ?: return null
		return if (open.generation == login.generation) LinkOffer(login.profile, login.active.name, login) else null
	}

	/** Links the profile named in [offer]. Call it only after the person said yes to it. Cancelling the caller stops it. */
	suspend fun link(offer: LinkOffer): LinkResult {
		if (!offer.use.claim()) return LinkResult.Failed(LinkFailure.OfferUsed)
		val login = offer.login
		return try {
			logins.ensureCurrent(login)
			login.run { linker.link(login) }.also { logins.ensureCurrent(login) }
		} catch (_: LoginEndedException) {
			LinkResult.Failed(LinkFailure.Other(SeerrFailure.ProfileChanged))
		}
	}

	/**
	 * Forgets the Seerr session of [profile], here and on the server. Call it when the profile signs out of the TV, or to disconnect it
	 * from requests while it stays signed in. Switching to another profile does not need it.
	 */
	suspend fun signOut(profile: ProfileKey) = withContext(NonCancellable) {
		val active = logins.current()?.takeIf { it.profile == profile }
		val cookies = active?.http?.cookies?.takeIf { it.hasSession }?.serialize().orEmpty()
		if (active != null) logins.restart(active)
		val stored = vault.remove(profile)
		cookies.ifEmpty { stored }.takeIf { it.isNotEmpty() }?.let { endOnServer(profile, it) }
	}

	/** Stops everything. The client cannot be used again. Stored sessions stay. */
	override fun close() {
		logins.close()
		scope.cancel()
	}

	private fun http(profile: ProfileKey) =
		SeerrHttp(config.origin, dispatcher, { gate.credentialFor(profile) }, report, config.http)

	/** Best effort: if no attempt gets an answer, the session ends by itself after Seerr's thirty days. */
	private fun endOnServer(profile: ProfileKey, cookies: List<String>) {
		scope.launch {
			val http = http(profile)
			try {
				http.cookies.restore(cookies)
				for (pause in logoutPauses) {
					delay(pause)
					val reply = withTimeoutOrNull(logoutTimeout) { http.send(ApiCall(Method.POST, listOf("auth", "logout"))) }
					if (reply is Reply.Answer) break
				}
			} finally {
				http.shutdown()
			}
		}
	}

	private companion object {
		val logoutTimeout = 10.seconds

		/** Before each attempt to end a session on the server, which may be out of reach when a profile signs out. */
		val logoutPauses = listOf(Duration.ZERO, 1.minutes, 10.minutes, 1.hours)
	}
}
