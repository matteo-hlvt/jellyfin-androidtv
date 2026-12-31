package app.crackflix.tv.seerr.parse

import app.crackflix.tv.seerr.DownloadService
import app.crackflix.tv.seerr.DownloadServiceDetails
import app.crackflix.tv.seerr.MediaServerType
import app.crackflix.tv.seerr.Permissions
import app.crackflix.tv.seerr.QualityProfile
import app.crackflix.tv.seerr.Quota
import app.crackflix.tv.seerr.Quotas
import app.crackflix.tv.seerr.RootFolder
import app.crackflix.tv.seerr.SeerrAccount
import app.crackflix.tv.seerr.SeerrSettings
import app.crackflix.tv.seerr.normaliseUserId

/** The answer of `/auth/me`: an account and the Jellyfin user it stands for, if it names one. */
internal class Identity(val account: SeerrAccount, val jellyfinUserId: String?)

internal fun parseIdentity(node: Node): Identity? {
	val id = node.int("id")?.takeIf { it > 0 } ?: return null
	val account = SeerrAccount(
		id = id,
		displayName = node.text("displayName") ?: node.text("jellyfinUsername") ?: "#$id",
		avatarPath = node.text("avatar"),
		permissions = Permissions(node.long("permissions") ?: 0),
	)
	return Identity(account, normaliseUserId(node.text("jellyfinUserId")))
}

/** @return Null when this is not the public settings object of a Seerr. */
internal fun parseSettings(node: Node): SeerrSettings? {
	if (node.bool("initialized") == null && node.lacks("applicationTitle")) return null
	return SeerrSettings(
		title = node.text("applicationTitle"),
		version = node.text("version"),
		partialRequestsEnabled = node.bool("partialRequestsEnabled"),
		specialsEnabled = node.bool("enableSpecialEpisodes"),
		movie4kEnabled = node.bool("movie4kEnabled"),
		series4kEnabled = node.bool("series4kEnabled"),
		mediaServerType = when (node.int("mediaServerType")) {
			1 -> MediaServerType.PLEX
			2 -> MediaServerType.JELLYFIN
			3 -> MediaServerType.EMBY
			4 -> MediaServerType.NOT_CONFIGURED
			else -> MediaServerType.UNKNOWN
		},
		hideAvailable = node.bool("hideAvailable"),
		newAccountsAllowed = node.bool("newPlexLogin"),
		initialized = node.bool("initialized"),
	)
}

internal fun parseQuotas(node: Node): Quotas? {
	val movies = node.node("movie") ?: return null
	val seasons = node.node("tv") ?: return null
	return Quotas(quota(movies), quota(seasons))
}

private fun quota(node: Node): Quota {
	// Seerr writes 0 for "no limit" and for "no window".
	val limit = node.int("limit")?.takeIf { it > 0 }
	val used = node.int("used") ?: 0
	return Quota(
		limit = limit,
		days = node.int("days")?.takeIf { it > 0 },
		used = used,
		remaining = limit?.let { node.int("remaining") ?: (it - used).coerceAtLeast(0) },
		restricted = node.bool("restricted") == true,
	)
}

internal fun parseService(node: Node): DownloadService? {
	val id = node.int("id") ?: return null
	return DownloadService(id, node.text("name") ?: "#$id", is4k = node.bool("is4k") == true, isDefault = node.bool("isDefault") == true)
}

internal fun parseServiceDetails(node: Node): DownloadServiceDetails? {
	val server = node.node("server") ?: return null
	return DownloadServiceDetails(
		service = parseService(server) ?: return null,
		defaultProfileId = server.int("activeProfileId"),
		defaultRootFolder = server.text("activeDirectory"),
		profiles = node.nodes("profiles").mapNotNull { profile ->
			profile.int("id")?.let { QualityProfile(it, profile.text("name") ?: "#$it") }
		},
		rootFolders = node.nodes("rootFolders").mapNotNull { folder ->
			folder.text("path")?.let { RootFolder(folder.int("id"), it, folder.long("freeSpace"), folder.long("totalSpace")) }
		},
	)
}
