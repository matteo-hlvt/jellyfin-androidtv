package app.crackflix.tv.seerr

/**
 * The Jellyfin profile that is signed in on the TV, as the app knows it at this moment.
 *
 * @property ready False while the app is replacing the session. Such a profile counts as nobody.
 * @property loginId Any number that differs for each sign-in. A `StateFlow` drops values nobody looked at in time; this makes
 * "signed out and in again as the same user" visible even then.
 * @property isSettled False while the app checks whether the session still holds. The profile stays who it is and keeps what it has, but
 * nothing is written in its name until the check is over.
 */
data class ActiveProfile(
	val serverId: String,
	val userId: String,
	val name: String,
	val ready: Boolean,
	val loginId: Long = 0,
	val isSettled: Boolean = true,
)

/** Identifies a profile across the app and this library. Ids are normalised, so hyphens and letter case do not matter. */
class ProfileKey private constructor(val serverId: String, val userId: String) {
	override fun equals(other: Any?): Boolean = other is ProfileKey && other.serverId == serverId && other.userId == userId
	override fun hashCode(): Int = 31 * serverId.hashCode() + userId.hashCode()
	override fun toString(): String = "ProfileKey($serverId, $userId)"

	companion object {
		/** Null when one of the ids cannot be a Jellyfin id. */
		fun of(serverId: String, userId: String): ProfileKey? {
			val server = normaliseServerId(serverId) ?: return null
			val user = normaliseUserId(userId) ?: return null
			return ProfileKey(server, user)
		}
	}
}

/** What a stored Seerr session belongs to. */
data class SessionKey(val profile: ProfileKey, val origin: SeerrOrigin) {
	/** A stable text form for use as a key in a preference file or database. */
	val storageName: String get() = "${profile.serverId}|${profile.userId}|${origin.value}"
}

private val userIdPattern = Regex("[0-9a-f]{32}")

/** Jellyfin writes ids with and without hyphens and in either case. The empty GUID stands for nobody. */
internal fun normaliseUserId(id: String?): String? = id
	?.trim()
	?.replace("-", "")
	?.lowercase()
	?.takeIf { userIdPattern.matches(it) && it.any { digit -> digit != '0' } }

internal fun normaliseServerId(id: String): String? = id.trim().replace("-", "").lowercase().ifEmpty { null }
