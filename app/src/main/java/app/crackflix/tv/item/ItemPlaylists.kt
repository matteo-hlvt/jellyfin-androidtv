package app.crackflix.tv.item

import app.crackflix.tv.text.Strings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import timber.log.Timber
import java.util.UUID

/** Adds the item of a page to playlists. */
class ItemPlaylists(
	private val store: ItemStore,
	private val repository: ItemPageRepository,
	private val strings: Strings,
	private val scope: CoroutineScope,
	private val report: (ItemEvent) -> Unit,
) {
	private var loading: Job? = null

	/** Loads the playlists the user may change. Those from an earlier time stay in the list meanwhile. */
	fun load() {
		if (loading?.isActive == true) return
		store.update { it.copy(playlists = it.playlists.copy(hasFailed = false)) }
		loading = scope.launch {
			try {
				val playlists = repository.playlists()
				store.update { it.copy(playlists = PlaylistsPart(playlists)) }
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to load the playlists")
				store.update { it.copy(playlists = it.playlists.copy(hasFailed = it.playlists.items == null)) }
			}
		}
	}

	fun addTo(id: String) {
		val playlist = store.details.playlists.items?.firstOrNull { it.id == id.toUUIDOrNull() } ?: return
		add(playlist.name.orEmpty()) { repository.addToPlaylist(playlist.id, it) }
	}

	fun create(name: String) = add(name) { repository.createPlaylist(name, it) }

	private fun add(name: String, send: suspend (UUID) -> Unit) {
		val item = store.details.item?.id ?: return
		scope.launch(start = CoroutineStart.UNDISPATCHED) {
			try {
				// Leaving the page does not stop what the user asked for.
				withContext(NonCancellable) { send(item) }
				report(ItemEvent.Confirm(strings[R.string.crackflix_item_playlist_added, name]))
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to add to a playlist")
				report(ItemEvent.Fail(R.string.crackflix_item_playlist_failed))
			}
		}
	}
}
