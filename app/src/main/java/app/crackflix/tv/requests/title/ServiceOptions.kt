package app.crackflix.tv.requests.title

import app.crackflix.tv.seerr.DownloadService
import app.crackflix.tv.seerr.DownloadServiceDetails
import app.crackflix.tv.seerr.ServiceChoice

/**
 * Where a request goes and in what quality, for accounts that may choose.
 *
 * @property servers Null while they load.
 * @property details of the server [serverId]. Null while they load, or when they could not be loaded.
 * @property isChosen Whether the person changed anything. Seerr has rules of its own for a request that leaves the choice to it, for
 * example for anime, so one that was not touched does.
 */
internal data class ServiceOptions(
	val servers: List<DownloadService>? = null,
	val serverId: Int? = null,
	val details: DownloadServiceDetails? = null,
	val profileId: Int? = null,
	val rootFolder: String? = null,
	val hasFailed: Boolean = false,
	val isChosen: Boolean = false,
) {
	val choice: ServiceChoice? get() = serverId?.takeIf { isChosen }?.let { ServiceChoice(it, profileId, rootFolder) }

	fun with(details: DownloadServiceDetails) = copy(
		details = details,
		profileId = (details.profiles.firstOrNull { it.id == details.defaultProfileId } ?: details.profiles.firstOrNull())?.id,
		rootFolder = (details.rootFolders.firstOrNull { it.path == details.defaultRootFolder } ?: details.rootFolders.firstOrNull())?.path,
	)
}
