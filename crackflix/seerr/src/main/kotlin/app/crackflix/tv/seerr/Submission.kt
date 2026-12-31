package app.crackflix.tv.seerr

/**
 * What a person wants to request. There is no way to name another account in it: Seerr takes the one of the session.
 *
 * @property seasons Season numbers of a series, empty for a movie.
 * @property service Null leaves server, quality and folder to Seerr. Setting it needs [Permissions.mayChooseService].
 */
class RequestDraft private constructor(
	val key: TitleKey,
	val seasons: Set<Int>,
	val is4k: Boolean,
	val service: ServiceChoice?,
) {
	override fun toString(): String = "RequestDraft($key, seasons=$seasons, is4k=$is4k)"

	companion object {
		fun movie(tmdbId: Int, is4k: Boolean = false, service: ServiceChoice? = null) =
			RequestDraft(TitleKey(MediaType.MOVIE, tmdbId), emptySet(), is4k, service)

		/** @param seasons At least one. 0 stands for specials. [SeriesDetails.requestableSeasons] tells which ones make sense. */
		fun series(tmdbId: Int, seasons: Set<Int>, is4k: Boolean = false, service: ServiceChoice? = null): RequestDraft {
			require(seasons.isNotEmpty() && seasons.all { it >= 0 }) { "A series is requested by its season numbers" }
			return RequestDraft(TitleKey(MediaType.SERIES, tmdbId), seasons.toSortedSet(), is4k, service)
		}
	}
}

data class ServiceChoice(val serverId: Int, val profileId: Int?, val rootFolder: String?)

/**
 * The question to show before anything is requested: this draft, in the name of [accountName]. It is good for one press, and only as
 * long as the same profile stays signed in with the same session of the same Seerr account. Create it with [SeerrRequests.prepare].
 *
 * @property autoApproved The request would be carried out at once instead of waiting for approval.
 */
class RequestConfirmation internal constructor(
	val draft: RequestDraft,
	val profile: ProfileKey,
	val profileName: String,
	val accountName: String,
	val autoApproved: Boolean,
	internal val verified: Login.Verified,
	internal val login: Login,
) {
	internal val use = SingleUse()

	override fun toString(): String = "RequestConfirmation($draft)"
}

/**
 * A request of which nobody knows whether Seerr recorded it. Nothing sends it again by itself: pass it to [SeerrRequests.refresh], and
 * ask the person again if it turns out not to exist.
 */
class UnresolvedRequest internal constructor(val draft: RequestDraft, val profile: ProfileKey) {
	override fun toString(): String = "UnresolvedRequest($draft)"
}

sealed interface SubmitResult {
	/** Seerr recorded the request under the account of the active profile. */
	data class Created(val request: SeerrRequest) : SubmitResult

	/** Nothing was requested. */
	data class Refused(val reason: RequestRefusal) : SubmitResult

	/** The request may or may not exist. */
	data class Uncertain(val request: UnresolvedRequest) : SubmitResult

	/** The profile changed while the request was on its way. It went out, if at all, in the name of the profile that confirmed it. */
	data object ProfileChangedWhileSending : SubmitResult

	/** Seerr recorded the request under another account. The session was destroyed. This is a fault, never an ordinary failure. */
	data class WrongOwner(val requestId: Int?) : SubmitResult
}

/** Why nothing was requested. Every [SeerrFailure] can be a reason too. */
sealed interface RequestRefusal {
	/** The confirmation was used before. */
	data object ConfirmationUsed : RequestRefusal

	/** Profile, sign-in, session or Seerr account are no longer the ones the person confirmed. */
	data object ConfirmationVoid : RequestRefusal

	/** The same title is being requested right now. */
	data object AlreadyRunning : RequestRefusal

	/** An earlier request for the title got no clear answer. Pass it to [SeerrRequests.refresh] first. */
	data class Unresolved(val request: UnresolvedRequest) : RequestRefusal

	/**
	 * The quota is used up, or what is left of it is less than the seasons that would be new.
	 *
	 * @property quota Null when Seerr did not tell the numbers.
	 */
	data class QuotaExceeded(val quota: Quota?) : RequestRefusal

	/** The account may not make this kind of request. */
	data object NotPermitted : RequestRefusal

	/** 4K requests are switched off in Seerr. */
	data object No4k : RequestRefusal

	data object AlreadyRequested : RequestRefusal

	/** All of the seasons are requested or available already. */
	data object NothingToRequest : RequestRefusal

	/**
	 * Seerr is set to take a series only as a whole. See [SeriesDetails.requestableSeasons].
	 *
	 * @property missing Seasons that would have to be requested too.
	 */
	data class SeriesIncomplete(val missing: Set<Int>) : RequestRefusal

	data object Blocklisted : RequestRefusal
}

sealed interface RefreshResult {
	/** It exists and belongs to the active profile. */
	data class Exists(val request: SeerrRequest) : RefreshResult

	/** It does not exist. The person may be asked again. */
	data object DoesNotExist : RefreshResult

	/** Still unknown. */
	data class Unknown(val failure: SeerrFailure) : RefreshResult
}

sealed interface CancelResult {
	data object Cancelled : CancelResult

	/** It was gone before. */
	data object NotFound : CancelResult

	/** It belongs to another account and was left alone. */
	data object NotOwned : CancelResult

	/** It is approved, declined or done, so it cannot be taken back. */
	data object NotPending : CancelResult

	data object AlreadyRunning : CancelResult

	/** No answer arrived. Trying again is safe: ownership and status are checked anew each time. */
	data object Uncertain : CancelResult

	data class Failed(val failure: SeerrFailure) : CancelResult
}
