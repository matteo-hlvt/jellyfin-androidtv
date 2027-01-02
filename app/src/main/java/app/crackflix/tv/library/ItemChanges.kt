package app.crackflix.tv.library

import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.androidtv.data.repository.ItemMutationRepository
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber
import java.time.Instant
import java.util.UUID

/** Changes what the profile thinks of an item. Every page that shows it loads again when it comes back on screen. */
class ItemChanges(private val mutations: ItemMutationRepository, private val dataRefreshService: DataRefreshService) {
	/** Returns whether the server accepted the change. */
	suspend fun setFavorite(id: UUID, isFavorite: Boolean): Boolean = attempt { mutations.setFavorite(id, isFavorite) }

	/** Marks an item as watched or not. For a series or season that means every episode. Returns whether the server accepted it. */
	suspend fun setWatched(id: UUID, isWatched: Boolean): Boolean = attempt {
		mutations.setPlayed(id, isWatched)
		dataRefreshService.lastPlayback = Instant.now()
	}

	private inline fun attempt(change: () -> Unit): Boolean = try {
		change()
		true
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to change an item")
		false
	}
}
