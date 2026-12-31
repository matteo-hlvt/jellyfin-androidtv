package app.crackflix.tv.library

import app.crackflix.tv.ui.model.Reflection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import timber.log.Timber
import kotlin.time.Duration.Companion.milliseconds

/**
 * Loads what a hero or pill says about the card that focus rests on, beyond what the list already knows about it. Use it on the main
 * thread.
 *
 * @param load emits the details of the item with this id, and again when it knows more. It emits nothing when there is nothing to add.
 */
class FocusedDetails(private val scope: CoroutineScope, private val load: suspend FlowCollector<Reflection>.(id: String) -> Unit) {
	private val _details = MutableStateFlow<Reflection?>(null)

	/** Null until the details of the focused card are there. */
	val details: StateFlow<Reflection?> = _details.asStateFlow()

	private val known = object : LinkedHashMap<String, Reflection>(MaxKnown, LoadFactor, true) {
		override fun removeEldestEntry(eldest: Map.Entry<String, Reflection>) = size > MaxKnown
	}
	private var focused: String? = null
	private var job: Job? = null

	fun onFocus(id: String) {
		if (id == focused && (job?.isActive == true || _details.value != null)) return
		focused = id
		job?.cancel()
		_details.value = known[id]
		if (id !in known) job = scope.launch { update(id) }
	}

	/** Forgets everything, because it may have changed. What is shown stays until the new details are there. */
	fun refresh() {
		known.clear()
		job?.cancel()
		job = focused?.let { id -> scope.launch { update(id) } }
	}

	private suspend fun update(id: String) {
		// Nobody reads what flies by.
		delay(Dwell)
		try {
			var details: Reflection? = null
			flow { load(id) }.collect {
				details = it
				_details.value = it
			}
			details?.let { known[id] = it }
		} catch (error: ApiClientException) {
			// The card itself already says most of it.
			Timber.w(error, "Unable to load the details of a focused item")
		}
	}

	private companion object {
		val Dwell = 250.milliseconds
		const val MaxKnown = 64
		const val LoadFactor = .75f
	}
}
