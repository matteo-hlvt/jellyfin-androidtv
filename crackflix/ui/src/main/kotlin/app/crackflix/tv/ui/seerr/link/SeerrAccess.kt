package app.crackflix.tv.ui.seerr.link

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.shell.ProfileBadge

/** Whether the signed-in profile can use Seerr, and if not, why. */
@Immutable
sealed interface SeerrAccess {
	data object Ready : SeerrAccess

	/** Not known yet. */
	data object Checking : SeerrAccess

	/** This app was built without a request server. */
	data object NotSetUp : SeerrAccess

	/** Seerr cannot be reached. It may be off, or this TV is not online or away from home: from here they all look the same. */
	data object Away : SeerrAccess

	/** The sign-in in front of Seerr turned this TV away. */
	data class Gated(val hasExpired: Boolean) : SeerrAccess

	/** The connection works, but Seerr itself does not answer. */
	data object Down : SeerrAccess

	/** This Seerr is connected to another media server than the one in use. */
	data class WrongServer(val serverName: String? = null) : SeerrAccess

	/** Something answers, but it is not a Seerr that can be used with the profiles on this TV. */
	data object Unusable : SeerrAccess

	/** The steps that connect [profile] to its account in Seerr. */
	sealed interface Linking : SeerrAccess {
		val profile: LinkProfile
	}

	/**
	 * The profile has no account in Seerr yet. Nothing happens until the user confirms.
	 *
	 * @param hasProfileChanged says that an attempt was stopped because another profile signed in meanwhile.
	 * @param hasEnded says that the profile was connected before and has to do it again.
	 */
	data class NotLinked(
		override val profile: LinkProfile,
		val hasProfileChanged: Boolean = false,
		val hasEnded: Boolean = false,
	) : Linking

	data class InProgress(override val profile: LinkProfile, val step: LinkStep = LinkStep.Starting) : Linking

	data class Linked(override val profile: LinkProfile) : Linking

	/** [reason] says why when that helps the user; without it a general text is shown. */
	data class Failed(override val profile: LinkProfile, val reason: String? = null) : Linking

	/** Seerr knows this TV as somebody else than [profile]. Nothing was requested. */
	data class Mismatch(override val profile: LinkProfile) : Linking
}

/** The profile that will be connected to Seerr. */
@Immutable
data class LinkProfile(val badge: ProfileBadge, val serverName: String? = null)

/** The steps of linking, in order. */
enum class LinkStep(@param:StringRes internal val label: Int) {
	Starting(R.string.crackflix_seerr_link_step_starting),
	Approving(R.string.crackflix_seerr_link_step_approving),
	CheckingAccount(R.string.crackflix_seerr_link_step_checking),
}

/** What the user can do while requests are not possible. */
@Immutable
class SeerrAccessActions(
	/** Finds out again whether Seerr can be used. */
	val onCheckAgain: () -> Unit = {},
	/** The user confirmed that the profile may be linked, or wants to try again after a failure or mismatch. */
	val onConnect: () -> Unit = {},
	/** The user does not want to link the profile now, or can do nothing here. Leave the section. */
	val onNotNow: () -> Unit = {},
	/** Stops linking. Nothing may be linked after this. */
	val onCancel: () -> Unit = {},
	/** Goes on to the section after linking. */
	val onContinue: () -> Unit = {},
)
