package app.crackflix.tv.requests.section

import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.LinkFailure
import app.crackflix.tv.seerr.LinkOffer
import app.crackflix.tv.seerr.LinkResult
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.SeerrClient
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.UnlinkedReason
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.seerr.link.LinkProfile
import app.crackflix.tv.ui.seerr.link.LinkStep
import app.crackflix.tv.ui.seerr.link.SeerrAccess
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import app.crackflix.tv.seerr.LinkStep as ClientStep

/** What the pages that connect a profile show besides the words of the request server. */
internal interface ProfileFacts {
	/** The library server of whoever is signed in. */
	val serverName: String?

	/** Picture and name of the profile an offer is for. */
	fun describe(offer: LinkOffer): LinkProfile
}

/** The profiles that were connected at some point since the app started. */
internal class ConnectedProfiles {
	private val profiles = HashSet<ProfileKey>()

	operator fun plusAssign(profile: ProfileKey) {
		profiles += profile
	}

	operator fun contains(profile: ProfileKey) = profile in profiles
}

/**
 * Whether the signed-in profile can use the section, and the way there: asks whether to connect it, and connects it after a yes.
 *
 * A question carries the offer it was made from. The answer goes to exactly this offer, so a yes to one profile can never connect another
 * one. Use it on the main thread.
 *
 * @param scope of the page. Connecting ends with it.
 * @param outside outlives the page, to take back a connection that came about while it was being cancelled.
 * @param onLogin somebody else signed in, or the same person again. Nothing that was loaded before may be shown any more.
 */
internal class SectionAccess(
	private val client: SeerrClient?,
	private val scope: CoroutineScope,
	private val outside: CoroutineScope,
	private val strings: Strings,
	private val connected: ConnectedProfiles,
	private val facts: ProfileFacts,
	private val onLogin: () -> Unit,
) {
	private class Question(val offer: LinkOffer, val generation: Long, val profile: LinkProfile)

	private class Attempt(val question: Question) {
		var job: Job? = null

		/** The client says nothing about the time before and after its own steps, so [before] stays until it does. */
		fun progress(state: SeerrState, before: SeerrAccess): SeerrAccess {
			val step = (state as? SeerrState.Linking)?.step?.shown ?: (before as? SeerrAccess.InProgress)?.step
			return SeerrAccess.InProgress(question.profile, step ?: LinkStep.Starting)
		}
	}

	private val _access = MutableStateFlow(if (client == null) SeerrAccess.NotSetUp else SeerrAccess.Checking)
	val access: StateFlow<SeerrAccess> = _access.asStateFlow()

	private var isVisible = false
	private var login: SeerrState.ForProfile? = null

	private var checking: Job? = null
	private var showsChecking = true

	private var question: Question? = null
	private var attempt: Attempt? = null
	private var undoing: Job? = null

	/** Whose question or attempt ended because the profile changed. */
	private var interrupted: ProfileKey? = null

	/** How the last attempt ended, until the user goes on. */
	private var newlyLinked: LinkProfile? = null
	private var failure: LinkFailure? = null

	init {
		if (client != null) scope.launch { client.state.collect(::onState) }
	}

	fun onShow() {
		val isFirst = !isVisible && _access.value == SeerrAccess.Checking
		isVisible = true
		when (client?.state?.value) {
			// It may have changed since somebody last looked. Later on that happens behind the page.
			is SeerrState.NotChecked, is SeerrState.Unavailable -> check(isShown = isFirst)
			else -> Unit
		}
	}

	/** Nobody is there to see how connecting ends, so it ends now. */
	fun onHide() {
		isVisible = false
		cancel()
	}

	fun onCheckAgain() = check(isShown = true)

	fun onConnect() {
		val client = client ?: return
		val question = question ?: return
		if (attempt != null) return
		this.question = null
		failure = null
		interrupted = null
		val attempt = Attempt(question)
		this.attempt = attempt
		attempt.job = scope.launch {
			undoing?.join()
			onResult(attempt, client.link(question.offer))
		}
		update()
	}

	/** Stops connecting. The profile is not connected afterwards, even if everything was done but for the news of it. */
	fun cancel() {
		val client = client ?: return
		val attempt = attempt ?: return
		this.attempt = null
		attempt.job?.cancel()
		undoing = outside.launch {
			val end = client.state.first { it !is SeerrState.Linking || it.generation != attempt.question.generation }
			if (end is SeerrState.Linked && end.generation == attempt.question.generation) client.signOut(end.profile)
		}
		update()
	}

	fun onContinue() {
		newlyLinked = null
		update()
	}

	private fun check(isShown: Boolean) {
		val client = client ?: return
		if (checking != null) return
		showsChecking = isShown
		checking = scope.launch {
			client.connect()
			checking = null
			update()
		}
		update()
	}

	private fun onResult(attempt: Attempt, result: LinkResult) {
		if (this.attempt !== attempt) return
		// After a change of the profile, onState takes the attempt down.
		if (client?.state?.value.generation == attempt.question.generation) {
			this.attempt = null
			when (result) {
				is LinkResult.Linked -> newlyLinked = attempt.question.profile
				is LinkResult.Failed -> failure = result.reason
			}
		}
		update()
	}

	private fun update() {
		client?.let { onState(it.state.value) }
	}

	private fun onState(state: SeerrState) {
		if (state.generation != login?.generation) startOver(state as? SeerrState.ForProfile)
		if (state is SeerrState.NotChecked && isVisible && checking == null) return check(isShown = true)
		if (state is SeerrState.Linked && undoing?.isActive != true) connected += state.profile
		_access.value = accessOf(state)
	}

	private fun startOver(login: SeerrState.ForProfile?) {
		this.login = login
		interrupted = (question ?: attempt?.question)?.offer?.profile ?: interrupted
		checking?.cancel()
		checking = null
		attempt?.job?.cancel()
		attempt = null
		question = null
		newlyLinked = null
		failure = null
		onLogin()
	}

	private fun accessOf(state: SeerrState): SeerrAccess {
		attempt?.let { return it.progress(state, before = _access.value) }
		return when (state) {
			SeerrState.NoProfile, is SeerrState.NotChecked -> SeerrAccess.Checking
			is SeerrState.Checking -> stillChecking
			is SeerrState.Unavailable -> if (checking != null || isUnseen) stillChecking else obstacleOf(state.problem, state.profile in connected)
			is SeerrState.OtherServer -> SeerrAccess.WrongServer(facts.serverName)
			// The rest of an attempt that was cancelled. The question comes back in a moment.
			is SeerrState.Linking -> _access.value as? SeerrAccess.InProgress ?: SeerrAccess.Checking
			is SeerrState.NotLinked -> questionOf(state)
			is SeerrState.Linked -> when {
				undoing?.isActive == true -> _access.value
				else -> newlyLinked?.let(SeerrAccess::Linked) ?: SeerrAccess.Ready
			}
		}
	}

	private val isUnseen get() = !isVisible && _access.value == SeerrAccess.Checking

	private val stillChecking get() = if (showsChecking) SeerrAccess.Checking else _access.value

	private fun questionOf(state: SeerrState.NotLinked): SeerrAccess {
		val question = question ?: client?.offerLink()?.let { Question(it, state.generation, facts.describe(it)) } ?: return SeerrAccess.Checking
		this.question = question
		val failure = failure
		return when {
			state.reason == UnlinkedReason.IDENTITY_MISMATCH -> SeerrAccess.Mismatch(question.profile)
			failure != null -> SeerrAccess.Failed(question.profile, failure.describe(strings, question.profile.badge.name))
			else -> SeerrAccess.NotLinked(
				question.profile,
				hasProfileChanged = interrupted.let { it != null && it != state.profile },
				hasEnded = state.reason == UnlinkedReason.SESSION_EXPIRED,
			)
		}
	}
}

private val SeerrState?.generation: Long? get() = (this as? SeerrState.ForProfile)?.generation

private val ClientStep.shown: LinkStep
	get() = when (this) {
		ClientStep.STARTING -> LinkStep.Starting
		ClientStep.APPROVING, ClientStep.WAITING -> LinkStep.Approving
		ClientStep.SIGNING_IN, ClientStep.CHECKING_ACCOUNT -> LinkStep.CheckingAccount
	}

/** Why the section cannot be used, and with [hasExpired] that it could be before. */
private fun obstacleOf(problem: AccessProblem, hasExpired: Boolean): SeerrAccess = when (problem) {
	is AccessProblem.GateBlocked -> SeerrAccess.Gated(hasExpired)
	is AccessProblem.Unreachable -> SeerrAccess.Away
	is AccessProblem.Down -> SeerrAccess.Down
	AccessProblem.NotSeerr, AccessProblem.NotSetUp, AccessProblem.NotJellyfin -> SeerrAccess.Unusable
}

/** What a person can do about a failure. Null when there is nothing more to say than that it failed. */
private fun LinkFailure.describe(strings: Strings, name: String): String? = when (this) {
	LinkFailure.NotApproved -> strings[R.string.crackflix_requests_not_approved]
	LinkFailure.TimedOut -> strings[R.string.crackflix_requests_timed_out]
	LinkFailure.AccountNotAllowed -> strings[R.string.crackflix_requests_no_account, name]
	LinkFailure.OfferUsed -> null
	is LinkFailure.Other -> strings[R.string.crackflix_requests_connection_lost].takeIf { failure is SeerrFailure.Access }
}
