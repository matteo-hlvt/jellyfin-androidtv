package app.crackflix.tv.calendar

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

/**
 * Loads what the calendar itself does not say about a release: about the one focus rests on, and about the one that is announced for
 * today. Whatever is only requested is complete already. Use it on the main thread.
 *
 * @param find the release with this id, while it is on the calendar.
 * @param onChange called when more is known.
 */
internal class KnownDetails(
	private val scope: CoroutineScope,
	private val library: LibraryReleases,
	private val find: (id: String) -> Release?,
	private val onChange: () -> Unit,
) {
	private val known = HashMap<String, ReleaseDetails>()
	private val outdated = HashSet<String>()
	private var announced: String? = null
	private var focusing: Job? = null
	private var announcing: Job? = null

	var focused: String? = null
		private set

	operator fun get(id: String): ReleaseDetails? = known[id]

	fun onFocus(id: String) {
		focused = id
		focusing?.cancel()
		focusing = scope.launch {
			// Nobody reads what flies by.
			delay(Dwell)
			load(id)
		}
	}

	fun onAnnounce(id: String) {
		if (id == announced && announcing?.isActive == true) return
		announced = id
		announcing?.cancel()
		announcing = scope.launch { load(id) }
	}

	/** What is known may have changed. It stays until it was loaded again, which happens at once for what is on screen. */
	fun expire() {
		outdated += known.keys
		focused?.let(::onFocus)
	}

	fun clear() {
		focusing?.cancel()
		announcing?.cancel()
		known.clear()
		focused = null
	}

	private suspend fun load(id: String) {
		if (id in known && id !in outdated) return
		val item = find(id)?.item ?: return
		try {
			known[id] = library.details(item)
			outdated -= id
			onChange()
		} catch (error: ApiClientException) {
			// The release itself already says most of it.
			Timber.w(error, "Unable to load the details of a release")
		}
	}

	private companion object {
		val Dwell = 250.milliseconds
	}
}
