package app.crackflix.tv.ui.login

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.model.Art
import java.time.Duration
import java.time.Instant
import kotlin.math.absoluteValue

/** What every sign-in screen shows around its content. */
@Immutable
data class LoginFrame(
	/** Name of the app with its version, as separate parts of the footer: "Crackflix", "3.1.0". */
	val footer: List<String>,
	/** Full-screen picture behind the page. Without one the page has a soft glow. */
	val splash: Art? = null,
	/** The line below the logo, such as who runs the server. */
	val byline: Byline? = null,
)

/** The server in the strip at the top of the page. */
@Immutable
data class ServerBadge(
	val name: String,
	/** Host without scheme or path. */
	val host: String? = null,
	val status: ServerStatus = ServerStatus.Unknown,
)

/** Whether a server answers. */
@Immutable
sealed interface ServerStatus {
	/** Not checked, or not finished yet. Nothing is claimed about the server. */
	data object Unknown : ServerStatus

	data class Online(val latencyMillis: Int? = null) : ServerStatus

	data object Offline : ServerStatus
}

/** The Quick Connect code of this TV and what became of it. */
@Immutable
sealed interface QuickConnectCode {
	/** The first code has not arrived yet. */
	data object Loading : QuickConnectCode

	/**
	 * A code that can be entered on another device.
	 *
	 * @param value the code as the server gave it. It can have any length and contain letters.
	 * @param expiresAt when it stops working. Null when that is unknown, which hides the remaining time.
	 * @param lifetime how long it was valid in total. Null hides the bar but keeps the remaining time.
	 */
	data class Ready(val value: String, val expiresAt: Instant? = null, val lifetime: Duration? = null) : QuickConnectCode

	/** The last code expired and the next one is on its way. [length] keeps as many boxes in place as the last code had. */
	data class Renewing(val length: Int = DefaultCodeLength) : QuickConnectCode

	/** The code was approved. [userName] is who approved it, once known. */
	data class SigningIn(val userName: String? = null) : QuickConnectCode

	/** The server does not offer Quick Connect. */
	data object Unavailable : QuickConnectCode

	/** There is no code because of a problem. [reason] is a sentence to display. Select tries again. */
	data class Failed(val reason: String? = null) : QuickConnectCode
}

/** Length of the codes Jellyfin gives out today, for the boxes shown before the first one is known. */
internal const val DefaultCodeLength = 6

/** A person whose sign-in is stored on this TV. */
@Immutable
data class SavedProfile(
	/** Stable id. Focus memory depends on it. */
	val id: String,
	val name: String,
	val picture: Art? = null,
	/** The small line below the name, such as a role. */
	val caption: String? = null,
	/** Hue of the tile behind the initial, 0 to 359. */
	val hue: Int = id.hashCode().absoluteValue % 360,
) {
	val initial: String get() = name.trim().take(1).uppercase()
}

/** A server this TV knows or has found. */
@Immutable
data class ServerEntry(
	/** Stable id, unique among saved and found servers together. */
	val id: String,
	val name: String,
	/** Address to display. */
	val address: String,
	val status: ServerStatus = ServerStatus.Unknown,
	/** Whether the TV uses this server now. */
	val isCurrent: Boolean = false,
)

/** Progress of a form after it was sent. */
@Immutable
sealed interface FormStatus {
	/** Nothing was sent yet, or the last attempt was cancelled. */
	data object Idle : FormStatus

	data object Checking : FormStatus

	/** The attempt failed. [reason] is a sentence to display. */
	data class Failed(val reason: String) : FormStatus
}

/** The password dialog. The app opens it by putting this into the state of a screen, because an expired sign-in can ask for it. */
@Immutable
data class PasswordSignIn(
	/** The profile that has to sign in again. Null asks for a user name as well. */
	val userName: String? = null,
	val status: FormStatus = FormStatus.Idle,
)
