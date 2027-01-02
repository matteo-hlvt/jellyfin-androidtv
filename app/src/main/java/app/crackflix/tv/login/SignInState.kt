package app.crackflix.tv.login

import app.crackflix.tv.ui.login.FormStatus
import app.crackflix.tv.ui.login.SavedProfile
import app.crackflix.tv.ui.login.ServerEntry
import app.crackflix.tv.ui.login.ServerStatus
import app.crackflix.tv.ui.model.Art
import java.util.UUID

/** The pages between starting the app and a signed-in profile. */
enum class SignInPage { QuickConnect, Profiles, Servers }

/** The server this TV signs in to. */
data class SignInServer(
	val id: UUID,
	val name: String,
	val address: String,
	/** The picture its owner chose for the sign-in page. */
	val splash: Art? = null,
)

/** The open password dialog. Without a [userName] it asks for one. */
data class PasswordRequest(val userName: String? = null)

/** Everything on the sign-in pages except the Quick Connect code, which `UserLoginViewModel` takes care of. */
data class SignInState(
	val page: SignInPage = SignInPage.QuickConnect,
	/** Null until one was found or picked. */
	val server: SignInServer? = null,
	/** Address of the server that is being looked for while [server] is null. */
	val expectedAddress: String? = null,
	/** Why nobody can sign in to the server, as a sentence. */
	val problem: String? = null,
	val serverStatus: ServerStatus = ServerStatus.Unknown,
	/** The profiles on this TV that belong to the server. */
	val profiles: List<SavedProfile> = emptyList(),
	/** The profile that is being signed in. */
	val openingId: String? = null,
	val password: PasswordRequest? = null,
	val savedServers: List<ServerEntry> = emptyList(),
	val foundServers: List<ServerEntry> = emptyList(),
	val isSearching: Boolean = false,
	/** Whether the TV itself has no network. */
	val isOffline: Boolean = false,
	/** The server in one of the lists that is being connected to. */
	val connectingId: String? = null,
	/** Progress of an address that was typed. */
	val addressStatus: FormStatus = FormStatus.Idle,
)
