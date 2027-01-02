package app.crackflix.tv.seerr

/**
 * The Seerr account that belongs to the active Jellyfin profile, proven by Seerr's own answer for the current session.
 *
 * @property id Seerr's number for the account. It has nothing to do with ids of Jellyfin.
 * @property avatarPath As Seerr gives it: a path on its origin, behind the gate, or an address elsewhere.
 */
data class SeerrAccount(
	val id: Int,
	val displayName: String,
	val avatarPath: String?,
	val permissions: Permissions,
)

/** The permissions a TV app has a use for, with Seerr's bit values. */
enum class Permission(internal val bit: Long) {
	ADMIN(2),
	MANAGE_USERS(8),
	MANAGE_REQUESTS(16),
	REQUEST(32),
	AUTO_APPROVE(128),
	AUTO_APPROVE_MOVIE(256),
	AUTO_APPROVE_SERIES(512),
	REQUEST_4K(1024),
	REQUEST_4K_MOVIE(2048),
	REQUEST_4K_SERIES(4096),
	REQUEST_ADVANCED(8192),
	REQUEST_VIEW(16384),
	AUTO_APPROVE_4K(32768),
	AUTO_APPROVE_4K_MOVIE(65536),
	AUTO_APPROVE_4K_SERIES(131072),
	REQUEST_MOVIE(262144),
	REQUEST_SERIES(524288),
}

data class Permissions(private val bits: Long) {
	/** Everything that applies. An administrator has all of them. */
	val granted: Set<Permission> get() = Permission.entries.filterTo(mutableSetOf(), ::has)

	fun has(permission: Permission): Boolean = bits and (permission.bit or Permission.ADMIN.bit) != 0L

	fun mayRequest(type: MediaType, is4k: Boolean): Boolean = when {
		is4k -> has(Permission.REQUEST_4K) || has(type.pick(Permission.REQUEST_4K_MOVIE, Permission.REQUEST_4K_SERIES))
		else -> has(Permission.REQUEST) || has(type.pick(Permission.REQUEST_MOVIE, Permission.REQUEST_SERIES))
	}

	/** Whether a request would skip the queue, so that the app can say so beforehand. */
	fun isAutoApproved(type: MediaType, is4k: Boolean): Boolean = has(Permission.MANAGE_REQUESTS) || when {
		is4k -> has(Permission.AUTO_APPROVE_4K) || has(type.pick(Permission.AUTO_APPROVE_4K_MOVIE, Permission.AUTO_APPROVE_4K_SERIES))
		else -> has(Permission.AUTO_APPROVE) || has(type.pick(Permission.AUTO_APPROVE_MOVIE, Permission.AUTO_APPROVE_SERIES))
	}

	/** Whether server, quality profile and root folder may be chosen. */
	val mayChooseService: Boolean get() = has(Permission.REQUEST_ADVANCED) || has(Permission.MANAGE_REQUESTS)

	override fun toString(): String = "Permissions($granted)"
}

private fun MediaType.pick(movie: Permission, series: Permission) = if (this == MediaType.MOVIE) movie else series

/** Series quota counts seasons, not series. */
data class Quotas(val movies: Quota, val seasons: Quota) {
	fun of(type: MediaType): Quota = if (type == MediaType.MOVIE) movies else seasons
}

/**
 * @property limit Null when there is none.
 * @property days Length of the sliding window. Null means the limit is for all time.
 * @property remaining Null when there is no limit.
 */
data class Quota(val limit: Int?, val days: Int?, val used: Int, val remaining: Int?, val restricted: Boolean) {
	/** Whether [amount] more can be requested: 1 for a movie, for a series the number of seasons that are not there or requested yet. */
	fun allows(amount: Int): Boolean = !restricted && (remaining == null || amount <= remaining)
}

/** Public settings of the Seerr instance. Null means it did not say. */
data class SeerrSettings(
	val title: String?,
	val version: String?,
	val partialRequestsEnabled: Boolean?,
	val specialsEnabled: Boolean?,
	val movie4kEnabled: Boolean?,
	val series4kEnabled: Boolean?,
	val mediaServerType: MediaServerType,
	val hideAvailable: Boolean?,
	val newAccountsAllowed: Boolean?,
	internal val initialized: Boolean?,
) {
	fun is4kEnabled(type: MediaType): Boolean = (if (type == MediaType.MOVIE) movie4kEnabled else series4kEnabled) == true
}

enum class MediaServerType { PLEX, JELLYFIN, EMBY, NOT_CONFIGURED, UNKNOWN }
