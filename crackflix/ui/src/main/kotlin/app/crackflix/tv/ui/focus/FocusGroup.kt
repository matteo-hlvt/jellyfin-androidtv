package app.crackflix.tv.ui.focus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import kotlin.math.abs

/** Something D-pad focus can be moved to: a control, a card, or a whole region that forwards focus to one of its children. */
@Stable
interface FocusTarget {
	/** False while there is nothing to land on, such as a row that only shows placeholders. */
	val canFocus: Boolean

	/** Moves focus here. Returns false when that is not possible, in which case focus stays where it was. */
	fun focus(): Boolean

	/** Where this target is on screen, or null while it is not laid out. */
	val bounds: Rect? get() = null
}

/** A child that focus moves to once it has loaded: the one at [index] of [group]. */
internal class AwaitedCell(val group: FocusGroup, val index: Int)

/** How a [FocusGroup] maps direction presses onto its children. */
sealed interface FocusLayout {
	/** Left and Right walk the children. */
	data object Row : FocusLayout

	/** Up and Down walk the children. */
	data object Column : FocusLayout

	/**
	 * All four directions walk the children, laid out left to right in rows of [columns].
	 *
	 * @param awaitsCells whether a slot without a key is a child that is still loading, which a press waits for. Otherwise there is
	 * nothing in it, and a press towards it leaves the group.
	 */
	data class Grid(val columns: Int, val awaitsCells: Boolean = false) : FocusLayout
}

/**
 * A row, grid, strip or list that owns D-pad movement between its children.
 *
 * Children are addressed by stable key, never by index: the group remembers the last focused key, and when that child is gone
 * after a refresh, focus lands on the nearest surviving child instead. A child that is not composed yet receives focus as soon
 * as it is, so lazily composed containers behave exactly like static ones.
 */
@Stable
class FocusGroup internal constructor(val id: String, lastKey: String? = null, lastIndex: Int = 0) : FocusTarget {
	private val children = HashMap<String, FocusTarget>()
	private var pendingKey: String? = null
	private var lastIndex = lastIndex

	/** Child keys in visual order. Null marks a slot that exists but cannot take focus: a placeholder or a disabled control. */
	var keys: List<String?> by mutableStateOf(emptyList(), referentialEqualityPolicy())
		private set

	/** The child that has, or last had, focus. */
	var lastKey: String? by mutableStateOf(lastKey)
		private set

	/** The child that has focus right now. Null while focus is outside this group. */
	var focusedKey: String? by mutableStateOf(null)
		private set

	/**
	 * Overrides memory: focus always enters on this child. Tab strips, the rail and the settings list use it to restore the
	 * selected item instead of the last focused one.
	 */
	var homeKey: () -> String? = { null }

	/** The child focus enters on as long as nothing has been focused yet. Null means the first one. */
	internal var initialKey: String? = null

	/** Called with the index of the child that is about to receive focus, so a scrolling container can move it into view. */
	internal var onReveal: (index: Int) -> Unit = {}

	/** The screen that owns this group. */
	internal var screen: ScreenFocus? = null

	/** Attaches the container of this group to an outer group. Set by [nestedIn]. */
	internal var slot: Modifier = Modifier

	/** Bounds of the whole container, set by [Modifier.focusGroup]. */
	internal var containerBounds: (() -> Rect?)? = null

	/** Horizontal extent of the container on screen. */
	internal val span: Pair<Float, Float>? get() = containerBounds?.invoke()?.let { it.left to it.right }

	val hasFocus: Boolean get() = focusedKey != null

	override val canFocus: Boolean get() = keys.any { it != null }

	override val bounds: Rect? get() = (focusedKey ?: lastKey)?.let(children::get)?.bounds

	/** Index of the child that has, or last had, focus. -1 when it is unknown. */
	val currentIndex: Int get() = (pendingKey ?: focusedKey ?: lastKey)?.let(keys::indexOf) ?: -1

	/** Index of the child that has focus, or that focus will enter on. -1 while there is none. */
	internal val entryIndex: Int get() = currentIndex.takeIf { it >= 0 } ?: resolveKey()?.let(keys::indexOf) ?: -1

	override fun focus(): Boolean {
		val key = resolveKey() ?: return false
		return focus(key)
	}

	/** Moves focus to the child closest to [x], unless this group always enters on its selected child. */
	internal fun focusClosestTo(x: Float): Boolean {
		if (homeKey() != null) return focus()
		val key = keys.filterNotNull().minByOrNull { key ->
			children[key]?.bounds?.let { (it.left - x).coerceAtLeast(x - it.right).coerceAtLeast(0f) } ?: Float.MAX_VALUE
		}
		return key != null && focus(key)
	}

	/** Moves focus to the child with [key]. */
	fun focus(key: String): Boolean {
		val index = keys.indexOf(key)
		if (index < 0) return false
		val child = children[key]
		if (child != null && !child.canFocus) return false

		screen?.claim(this)
		onReveal(index)
		// Stays set until the child reports focus. A child that is not composed yet requests it as soon as it attaches.
		pendingKey = key
		if (child != null && !child.focus()) {
			pendingKey = null
			return false
		}
		return true
	}

	/**
	 * Moves focus to the child at [index]. A child that has not loaded yet is scrolled into view and gets focus once it has a key,
	 * unless focus moves elsewhere first.
	 */
	fun focusAt(index: Int): Boolean {
		if (index !in keys.indices) return false
		keys[index]?.let { return focus(it) }
		onReveal(index)
		screen?.awaited = AwaitedCell(this, index)
		return true
	}

	/** Moves focus one step. Returns false at the edge of the group. */
	fun move(move: Move, layout: FocusLayout, isRtl: Boolean = false): Boolean {
		val forward = if (isRtl) Move.Left else Move.Right
		val backward = if (isRtl) Move.Right else Move.Left
		return when (layout) {
			FocusLayout.Row -> when (move) {
				forward -> step(1)
				backward -> step(-1)
				else -> false
			}

			FocusLayout.Column -> when (move) {
				Move.Down -> step(1)
				Move.Up -> step(-1)
				else -> false
			}

			is FocusLayout.Grid -> moveInGrid(move, layout, forward, backward)
		}
	}

	private fun step(direction: Int): Boolean {
		var index = currentIndex
		if (index < 0) return focus()
		do {
			index += direction
		} while (index in keys.indices && keys[index] == null)
		return keys.getOrNull(index)?.let(::focus) ?: false
	}

	private fun moveInGrid(move: Move, layout: FocusLayout.Grid, forward: Move, backward: Move): Boolean {
		val columns = layout.columns
		val index = currentIndex
		if (index < 0) return focus()
		val column = index % columns
		val target = when (move) {
			forward -> if (column == columns - 1) return false else index + 1
			backward -> if (column == 0) return false else index - 1
			Move.Up -> index - columns
			// The last row may be shorter than the ones above it.
			else -> if (index + columns <= keys.lastIndex || index / columns == keys.lastIndex / columns) index + columns else keys.lastIndex
		}
		return if (layout.awaitsCells) focusAt(target) else keys.getOrNull(target)?.let(::focus) ?: false
	}

	/** The child focus should enter on: the selected or remembered one, else its nearest surviving neighbour. */
	private fun resolveKey(): String? {
		homeKey()?.takeIf(keys::contains)?.let { return it }
		lastKey?.takeIf(keys::contains)?.let { return it }
		if (lastKey == null) initialKey?.takeIf(keys::contains)?.let { return it }
		if (keys.isEmpty()) return null
		val origin = lastIndex.coerceIn(keys.indices)
		return keys.indices
			.filter { keys[it] != null }
			.minByOrNull { abs(it - origin) * 2 + if (it > origin) 1 else 0 }
			?.let(keys::get)
	}

	/** Replaces the children. A refresh never moves focus unless the focused child itself is gone. */
	internal fun updateKeys(newKeys: List<String?>) {
		if (newKeys == keys) return
		val couldFocus = canFocus
		keys = newKeys
		val remembered = lastKey?.let(newKeys::indexOf) ?: -1
		if (remembered >= 0) lastIndex = remembered
		if (pendingKey != null && pendingKey !in newKeys) pendingKey = null
		screen?.focusAwaited(this)
		screen?.onGroupChanged(this, becameFocusable = !couldFocus && canFocus, lostFocusedChild = remembered < 0 && lastKey != null)
	}

	/** Whether focus is waiting for the child with [key] to be composed. */
	internal fun isPending(key: String) = pendingKey == key

	internal fun attach(key: String, target: FocusTarget) {
		children[key] = target
	}

	internal fun detach(key: String, target: FocusTarget) {
		if (children[key] === target) children.remove(key)
	}

	internal fun onChildFocusChanged(key: String, hasFocus: Boolean) {
		if (hasFocus) {
			val isNew = focusedKey != key
			focusedKey = key
			lastKey = key
			pendingKey = null
			val index = keys.indexOf(key)
			if (index >= 0) {
				lastIndex = index
				// Focus can also arrive from TalkBack or a pointer, without going through focus(key).
				if (isNew) onReveal(index)
			}
			screen?.onGroupFocused(this)
		} else if (focusedKey == key) {
			focusedKey = null
		}
	}

	/** Forgets the remembered child, so the next entry lands on the first one. */
	fun reset() {
		pendingKey = null
		lastKey = null
		lastIndex = 0
	}

	/** Makes [key] the child that focus enters on next, without moving focus. */
	fun remember(key: String) {
		lastKey = key
		val index = keys.indexOf(key)
		if (index >= 0) lastIndex = index
	}

	/** Whether the child with [key] has focus, as state that only changes for the two children a move touches. */
	@Composable
	fun isFocused(key: String): State<Boolean> = remember(this, key) { derivedStateOf { focusedKey == key } }

	internal companion object {
		val Saver = listSaver<FocusGroup, Any?>(
			save = { listOf(it.id, it.lastKey, it.lastIndex) },
			restore = { FocusGroup(it[0] as String, it[1] as String?, it[2] as Int) },
		)
	}
}

/**
 * Remembers a [FocusGroup] and registers it with the surrounding [ScreenFocus]. Its memory survives leaving composition and
 * navigating back.
 *
 * @param keys child keys in order; null for slots that cannot take focus.
 * @param homeKey the child focus always enters on, for groups that restore a selection rather than the last focused child.
 * @param initialKey the child focus enters on during a first visit. Defaults to the first one.
 * @param owner the screen this group belongs to. Rows nested in another group pass null: the outer group represents them.
 */
@Composable
fun rememberFocusGroup(
	id: String,
	keys: List<String?>,
	homeKey: String? = null,
	initialKey: String? = null,
	owner: ScreenFocus? = LocalScreenFocus.current,
): FocusGroup {
	val group = rememberSaveable(id, saver = FocusGroup.Saver) { FocusGroup(id) }
	DisposableEffect(group, owner) {
		owner?.attach(group)
		onDispose { owner?.detach(group) }
	}
	SideEffect {
		group.screen = owner
		group.homeKey = { homeKey }
		group.initialKey = initialKey
		group.updateKeys(keys)
	}
	return group
}

/**
 * Makes this group the child [key] of [parent], wherever `Modifier.focusGroup` places it. For layouts that create a nested group but
 * leave its container to their content, which has to come after this call.
 */
@Composable
internal fun FocusGroup.nestedIn(parent: FocusGroup, key: String): FocusGroup =
	remember(this, parent, key) { apply { slot = Modifier.focusItem(parent, key, this) } }
