package app.crackflix.tv.playback

import android.content.Context
import app.crackflix.tv.library.LibraryRepository
import kotlinx.coroutines.suspendCancellableCoroutine
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.ui.playback.PlaybackLauncher
import org.jellyfin.androidtv.util.PlaybackHelper
import org.jellyfin.androidtv.util.apiclient.Response
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.extensions.ticks
import java.util.UUID
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Starts items in the player of the original client, including what should play after them. */
class PlaybackStarter(
	private val library: LibraryRepository,
	private val playbackHelper: PlaybackHelper,
	private val playbackLauncher: PlaybackLauncher,
	private val playbackControllerContainer: PlaybackControllerContainer,
	private val userPreferences: UserPreferences,
) {
	/**
	 * Plays the item [id].
	 *
	 * @param from where to start. Null continues where the profile stopped watching.
	 * @return false when there is nothing to play. Throws when the server cannot be reached.
	 */
	suspend fun play(context: Context, id: UUID, from: Duration? = null, shuffle: Boolean = false): Boolean {
		val asked = library.item(id)
		// A series goes on with the episode that is up next. One that was watched to the end has none and begins again.
		val next = if (asked.type == BaseItemKind.SERIES && from == null && !shuffle) library.nextUp(id, limit = 1).firstOrNull() else null
		val item = next ?: asked
		val position = from ?: resumePosition(item)
		val withIntros = position == Duration.ZERO && item.type == BaseItemKind.MOVIE
		val items = itemsToPlay(context, item, withIntros, shuffle)
			.let { if (item.type == BaseItemKind.SERIES && !shuffle) it.withoutFirstSpecials() else it }
		if (items.isEmpty()) return false

		playbackLauncher.launch(
			context = context,
			items = items,
			position = position.inWholeMilliseconds.toInt(),
			replace = playbackControllerContainer.playbackController?.hasFragment() == true,
			shuffle = shuffle,
		)
		return true
	}

	/** The server puts specials before the first season. A series does not begin with them, unless there is nothing else. */
	private fun List<BaseItemDto>.withoutFirstSpecials() = dropWhile { it.parentIndexNumber == 0 }.ifEmpty { this }

	private fun resumePosition(item: BaseItemDto): Duration {
		val stoppedAt = item.userData?.playbackPositionTicks?.ticks ?: return Duration.ZERO
		val stepBack = userPreferences[UserPreferences.resumeSubtractDuration].toIntOrNull()?.seconds ?: Duration.ZERO
		return (stoppedAt - stepBack).coerceAtLeast(Duration.ZERO)
	}

	@Suppress("DEPRECATION")
	private suspend fun itemsToPlay(context: Context, item: BaseItemDto, withIntros: Boolean, shuffle: Boolean): List<BaseItemDto> =
		suspendCancellableCoroutine { continuation ->
			playbackHelper.getItemsToPlay(context, item, withIntros, shuffle, object : Response<List<BaseItemDto>>() {
				override fun onResponse(response: List<BaseItemDto>) = continuation.resume(response)
				override fun onError(exception: Exception) = continuation.resumeWithException(exception)
			})
		}
}
