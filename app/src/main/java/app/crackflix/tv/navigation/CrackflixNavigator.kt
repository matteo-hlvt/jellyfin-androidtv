package app.crackflix.tv.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.compose.LocalViewModelStoreOwner
import app.crackflix.tv.ui.shell.RailDestination
import kotlinx.serialization.SerializationException
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * The pages inside one [CrackflixFragment], oldest first. The last one is on screen; the others keep their view models and the
 * state of their interface until they are closed.
 *
 * Home is always the first page of a stack that was started from the rail, so it is still there, as it was, when the user returns.
 */
@Stable
class CrackflixNavigator(private val saved: SavedStateHandle) : ViewModel() {
	@Serializable
	data class Entry(val id: Int, val route: Route)

	private val stores = HashMap<Int, ViewModelStore>()

	var entries: List<Entry> by mutableStateOf(restore())
		private set

	val current: Entry get() = entries.last()

	val canGoBack: Boolean get() = entries.size > 1

	/** Whether BACK should move to the rail before it leaves the page. */
	val isRoot: Boolean get() = current.route is Route.Root

	/** The rail item to mark: the one the visible page was reached from. */
	val destination: RailDestination?
		get() = entries.asReversed().firstNotNullOfOrNull { (it.route as? Route.Root)?.destination }

	/** Shows [route] on top of the current page. A second press on the same item does nothing. */
	fun open(route: Route) {
		if (route == current.route) return
		update(entries + Entry(nextId(), route))
	}

	/** Shows a page of the rail and closes everything except Home. */
	fun openRoot(route: Route.Root) {
		val home = entries.firstOrNull { it.route == Route.Home } ?: Entry(nextId(), Route.Home)
		update(if (route == Route.Home) listOf(home) else listOf(home, Entry(nextId(), route)))
	}

	/** Closes the current page. Returns false when it is the only one. */
	fun back(): Boolean {
		if (!canGoBack) return false
		update(entries.dropLast(1))
		return true
	}

	/** Replaces the current page, for one that turns out to be somewhere else. */
	fun replace(route: Route) = update(entries.dropLast(1) + Entry(nextId(), route))

	internal fun ownerOf(entry: Entry): ViewModelStoreOwner {
		val store = stores.getOrPut(entry.id) { ViewModelStore() }
		return object : ViewModelStoreOwner {
			override val viewModelStore = store
		}
	}

	/** Clears the view models of closed pages. Call it once those have left the screen. Returns the ids of those pages. */
	internal fun clearClosed(): List<Int> {
		val open = entries.mapTo(HashSet()) { it.id }
		val closed = stores.keys.filterNot(open::contains)
		closed.forEach { stores.remove(it)?.clear() }
		return closed
	}

	override fun onCleared() {
		stores.values.forEach(ViewModelStore::clear)
		stores.clear()
	}

	private fun nextId() = entries.maxOf { it.id } + 1

	private fun update(value: List<Entry>) {
		entries = value
		saved[KeyEntries] = Json.encodeToString(value)
	}

	private fun restore(): List<Entry> {
		val entries = saved.get<String>(KeyEntries)?.let { decode<List<Entry>>(it) }
		if (!entries.isNullOrEmpty()) return entries
		return listOf(Entry(0, saved.get<String>(ArgumentRoute)?.let { decode<Route>(it) } ?: Route.Home))
	}

	private inline fun <reified T> decode(value: String): T? = try {
		Json.decodeFromString<T>(value)
	} catch (_: SerializationException) {
		// Written by another version of the app.
		null
	}

	companion object {
		/** Fragment argument with the first page as JSON. */
		const val ArgumentRoute = "route"
		private const val KeyEntries = "entries"
	}
}

/** Shows the current page of [navigator]. Every page has its own view models and keeps its focus and scroll position. */
@Composable
fun NavigationStack(navigator: CrackflixNavigator, content: @Composable (Route) -> Unit) {
	val states = rememberSaveableStateHolder()
	val entry = navigator.current
	// Without the key, a page takes over the controls of the last one if both are of the same kind, and moves the focus memory with them.
	key(entry.id) {
		states.SaveableStateProvider(entry.id) {
			val owner = remember(navigator, entry.id) { navigator.ownerOf(entry) }
			CompositionLocalProvider(LocalViewModelStoreOwner provides owner) { content(entry.route) }
		}
	}
	LaunchedEffect(navigator.entries) { navigator.clearClosed().forEach(states::removeState) }
}
