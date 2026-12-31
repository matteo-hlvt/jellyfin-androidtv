package app.crackflix.tv.requests.title

import app.crackflix.tv.item.ItemText
import app.crackflix.tv.seerr.DownloadServiceDetails
import app.crackflix.tv.seerr.RootFolder
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.seerr.detail.RequestOption
import org.jellyfin.androidtv.R
import java.util.Locale

/** Shows where a request goes and in what quality, to accounts that may choose. A row that cannot be filled is not there. */
internal class ServiceOptionsMapper(private val itemText: ItemText, private val strings: Strings) {
	fun quality(services: ServiceOptions?): RequestOption? = option(services) { details ->
		RequestOption(
			value = details.profiles.firstOrNull { it.id == services?.profileId }?.name,
			choices = details.profiles.map { Option(it.id.toString(), it.name) },
			selected = services?.profileId?.toString(),
		).takeIf { it.value != null }
	}

	fun rootFolder(services: ServiceOptions?): RequestOption? = option(services) { details ->
		val folder = details.rootFolders.firstOrNull { it.path == services?.rootFolder }
		RequestOption(
			value = folder?.path,
			detail = folder?.let(::free),
			choices = details.rootFolders.map { Option(it.path, it.path, value = free(it)) },
			selected = folder?.path,
		).takeIf { folder != null }
	}

	fun server(services: ServiceOptions?): RequestOption? {
		if (services == null) return null
		val servers = services.servers ?: return RequestOption(value = null).takeIf { !services.hasFailed }
		val server = servers.firstOrNull { it.id == services.serverId } ?: return null
		return RequestOption(server.name, choices = servers.map { Option(it.id.toString(), it.name) }, selected = server.id.toString())
	}

	/** An option of the chosen server. It says that it is loading until the server is known, and is not there if it stays unknown. */
	private fun option(services: ServiceOptions?, show: (DownloadServiceDetails) -> RequestOption?): RequestOption? {
		if (services == null || services.hasFailed || services.servers?.isEmpty() == true) return null
		return if (services.details == null) RequestOption(value = null) else show(services.details)
	}

	private fun free(folder: RootFolder): String? {
		val bytes = folder.freeBytes?.takeIf { it > 0 } ?: return null
		if (bytes < Tera) return strings[R.string.crackflix_request_title_free, itemText.size(bytes)]
		return strings[R.string.crackflix_request_title_free_terabytes, "%.1f".format(Locale.getDefault(), bytes / Tera)]
	}

	private companion object {
		const val Tera = 1e12
	}
}
