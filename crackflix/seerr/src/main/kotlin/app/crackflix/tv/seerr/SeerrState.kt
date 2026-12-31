package app.crackflix.tv.seerr

/**
 * Where the active profile stands with Seerr. Each state that concerns a profile names it, so a screen can tell a value of the
 * previous profile from one of its own.
 */
sealed interface SeerrState {
	/** Nobody is signed in, or the app is still working on it. */
	data object NoProfile : SeerrState

	sealed interface ForProfile : SeerrState {
		val profile: ProfileKey

		/** Grows with every change of the active profile, every sign-out and every restored sign-in. */
		val generation: Long
	}

	/** The active profile is on a Jellyfin server this Seerr does not belong to. */
	data class OtherServer(override val profile: ProfileKey, override val generation: Long) : ForProfile

	/** Nothing was tried yet. Call [SeerrClient.connect]. */
	data class NotChecked(override val profile: ProfileKey, override val generation: Long) : ForProfile

	data class Checking(override val profile: ProfileKey, override val generation: Long) : ForProfile

	data class Unavailable(
		override val profile: ProfileKey,
		override val generation: Long,
		val problem: AccessProblem,
	) : ForProfile

	/**
	 * Seerr is there, but the profile has to be linked first.
	 *
	 * @property reason Why an earlier session no longer counts, or null if there was none.
	 */
	data class NotLinked(
		override val profile: ProfileKey,
		override val generation: Long,
		val settings: SeerrSettings,
		val reason: UnlinkedReason? = null,
	) : ForProfile

	data class Linking(override val profile: ProfileKey, override val generation: Long, val step: LinkStep) : ForProfile

	/** Requests are possible, in the name of [account]. */
	data class Linked(
		override val profile: ProfileKey,
		override val generation: Long,
		val account: SeerrAccount,
		val settings: SeerrSettings,
	) : ForProfile
}

enum class UnlinkedReason {
	/** Seerr ended the session. */
	SESSION_EXPIRED,

	/** Seerr answered for another account, or did not say for which. That session was destroyed. */
	IDENTITY_MISMATCH,
}

enum class LinkStep { STARTING, APPROVING, WAITING, SIGNING_IN, CHECKING_ACCOUNT }

/**
 * The question "Shall requests on this TV be made in the name of [profileName]?". Pass it to [SeerrClient.link] only after the
 * person said yes. It is good for one attempt and for the login it was created in.
 */
class LinkOffer internal constructor(val profile: ProfileKey, val profileName: String, internal val login: Login) {
	internal val use = SingleUse()

	override fun toString(): String = "LinkOffer($profile)"
}

sealed interface LinkResult {
	data class Linked(val account: SeerrAccount) : LinkResult
	data class Failed(val reason: LinkFailure) : LinkResult
}

sealed interface LinkFailure {
	/** The offer was used before. Create a new one. */
	data object OfferUsed : LinkFailure

	/** Jellyfin did not approve the code. */
	data object NotApproved : LinkFailure

	/** The code was approved, but Seerr did not see it in time, or it expired. */
	data object TimedOut : LinkFailure

	/** Seerr does not know this Jellyfin user and does not accept new ones. An administrator has to import the account. */
	data object AccountNotAllowed : LinkFailure

	/** Everything that can go wrong elsewhere too, including a change of the profile and an answer for another account. */
	data class Other(val failure: SeerrFailure) : LinkFailure
}
