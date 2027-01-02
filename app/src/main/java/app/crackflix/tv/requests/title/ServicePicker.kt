package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.DownloadService
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.ui.seerr.detail.RequestOptionKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Loads what an account may choose for a request from [server], and remembers the choice. */
internal class ServicePicker(
	private val key: TitleKey,
	private val store: TitleStore,
	private val server: RequestServer,
	private val scope: CoroutineScope,
) {
	private var loading: Job? = null

	/** Offers the servers, with the usual one chosen. Loads them once. */
	fun load() {
		if (store.data.value.services?.details != null) return
		store.data.value.viewer?.let { viewer -> store.update(viewer.generation) { it.copy(services = ServiceOptions()) } }
		loading?.cancel()
		loading = scope.launch {
			val servers = server.client?.requests?.services(key.type)?.getOrNull()?.filterNot(DownloadService::is4k)
			val chosen = servers?.firstOrNull { it.isDefault } ?: servers?.firstOrNull()
			change { it.copy(servers = servers, serverId = chosen?.id, hasFailed = servers == null) }
			if (chosen != null) loadService(chosen.id)
		}
	}

	private suspend fun loadService(id: Int) {
		val details = server.client?.requests?.serviceDetails(key.type, id)?.getOrNull()
		change { if (it.serverId != id) it else details?.let(it::with) ?: it.copy(hasFailed = true) }
	}

	fun onOption(kind: RequestOptionKind, id: String) = when (kind) {
		RequestOptionKind.Quality -> change { it.copy(profileId = id.toIntOrNull(), isChosen = true) }
		RequestOptionKind.RootFolder -> change { it.copy(rootFolder = id, isChosen = true) }
		RequestOptionKind.Server -> {
			val chosen = id.toInt()
			// Quality and folder belong to a server.
			change { ServiceOptions(servers = it.servers, serverId = chosen, isChosen = true) }
			loading?.cancel()
			loading = scope.launch { loadService(chosen) }
		}
	}

	private fun change(change: (ServiceOptions) -> ServiceOptions) {
		val viewer = store.data.value.viewer ?: return
		store.update(viewer.generation) { data -> data.copy(services = data.services?.let(change)) }
	}
}
