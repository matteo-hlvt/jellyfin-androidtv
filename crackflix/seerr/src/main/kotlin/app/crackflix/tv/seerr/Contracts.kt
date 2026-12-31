package app.crackflix.tv.seerr

import kotlin.time.Duration

/**
 * Keeps Seerr sessions between app starts. The app implements it with encrypted storage.
 * The value is opaque, bound to its key and useless for another profile; a mix-up is detected and refused.
 * Exceptions are treated as "nothing stored".
 */
interface SessionStore {
	suspend fun load(key: SessionKey): Secret?
	suspend fun save(key: SessionKey, session: Secret)
	suspend fun remove(key: SessionKey)
}

/** What the app needs to approve a Quick Connect code with the Jellyfin session of exactly [profile]. */
class ApprovalRequest internal constructor(val profile: ProfileKey, val code: Secret) {
	override fun toString(): String = "ApprovalRequest($profile, code redacted)"
}

/**
 * Approves a Quick Connect code in Jellyfin. The app implements it with the active Jellyfin session, whose token never reaches
 * this library. It must return false if its session is not the one of [ApprovalRequest.profile].
 */
fun interface JellyfinApprover {
	suspend fun approve(request: ApprovalRequest): Boolean
}

/** What gets a request past the sign-in gate in front of Seerr. */
sealed interface GateCredential {
	/** A cookie of the gate, sent next to Seerr's own. */
	class Cookie(val name: String, val value: Secret) : GateCredential {
		override fun toString(): String = "GateCredential.Cookie($name, redacted)"
	}

	/** Sent as `Authorization: Bearer`. */
	class Bearer(val token: Secret) : GateCredential {
		override fun toString(): String = "GateCredential.Bearer(redacted)"
	}
}

/**
 * Supplies the gate credential of one profile. It is asked before every call, so an implementation should answer from memory.
 * It must never hand out the credential of another profile. After 30 seconds the call goes out without one.
 */
fun interface GateCredentialSource {
	suspend fun credentialFor(profile: ProfileKey): GateCredential?

	companion object {
		/** No way past a gate. */
		val None = GateCredentialSource { null }
	}
}

/** Something worth a line in a diagnostic log. No event contains cookies, codes, secrets, addresses with secrets, titles or names. */
sealed interface SeerrEvent {
	/**
	 * @property route The path with ids replaced, for example `movie/{id}`.
	 * @property took How long the answer took. Null when there was none.
	 */
	data class Call(val method: String, val route: String, val outcome: String, val took: Duration?) : SeerrEvent

	/** A session answered for another Jellyfin user, or for none, and was destroyed. */
	data class IdentityRejected(val where: String) : SeerrEvent

	/** Seerr recorded a request under another account. This must never happen and should be reported loudly. */
	data class OwnershipViolation(val requestId: Int?) : SeerrEvent

	/** Seerr listed requests of other accounts although only the own ones were asked for. They were dropped. */
	data class ForeignRequestsDropped(val count: Int) : SeerrEvent
}
