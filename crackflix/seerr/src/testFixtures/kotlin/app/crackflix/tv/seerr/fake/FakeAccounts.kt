package app.crackflix.tv.seerr.fake

import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** An account of [FakeSeerr]. A limit of 0 means none, as in Seerr. */
data class FakeAccount(
	val id: Int,
	val jellyfinUserId: String?,
	val name: String,
	val permissions: Long = PERMISSION_REQUEST,
	val movieLimit: Int = 0,
	val seasonLimit: Int = 0,
	val quotaDays: Int = 7,
) {
	internal fun has(vararg permissions: Long): Boolean = (permissions.sum() or PERMISSION_ADMIN) and this.permissions != 0L

	internal fun toJson(): JsonObject = buildJsonObject {
		put("id", id)
		put("displayName", name)
		put("jellyfinUsername", name)
		put("jellyfinUserId", jellyfinUserId)
		put("plexId", JsonNull)
		put("userType", 3)
		put("permissions", permissions)
		put("avatar", "/avatarproxy/$jellyfinUserId?v=1")
		put("email", "${name.lowercase()}@example.com")
		putJsonObject("settings") { put("locale", "") }
	}

	companion object {
		const val PERMISSION_ADMIN = 2L
		const val PERMISSION_MANAGE_REQUESTS = 16L
		const val PERMISSION_REQUEST = 32L
		const val PERMISSION_AUTO_APPROVE = 128L
		const val PERMISSION_REQUEST_4K = 1024L
		const val PERMISSION_ADVANCED = 8192L
		const val PERMISSION_REQUEST_VIEW = 16384L
	}
}

/** Something [FakeSeerr] does once instead of answering properly. */
sealed interface Fault {
	/** The call is executed, but its answer never arrives. */
	data object LostAnswer : Fault

	/** The call times out without having been executed. The client cannot tell this from [LostAnswer]. */
	data object LostCall : Fault

	/** No connection comes about. */
	data object NoConnection : Fault

	/** @property body Sent as JSON. */
	data class Answer(val code: Int, val body: String) : Fault
}

/** What the gate in front of the fake does with a call that lacks its cookie. */
enum class GateStyle { UNAUTHORIZED, REDIRECT, SIGN_IN_PAGE }

/** One call as it arrived. @property accountId The account its session belonged to, or null without a valid session. */
data class FakeCall(
	val method: String,
	val path: String,
	val query: Map<String, String>,
	val accountId: Int?,
	val cookies: Map<String, String>,
)

/** One call that tried to change something. @property body As sent, or null for a deletion. */
data class FakeWrite(val method: String, val path: String, val accountId: Int?, val body: String?)
