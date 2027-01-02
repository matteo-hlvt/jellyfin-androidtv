package app.crackflix.tv.ui.focus

import android.view.View
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Decides which layer of the app owns focus: the page, the rail, or the overlay on top. One instance per window. */
@Stable
class FocusHost {
	/** The layer that currently owns focus and takes it back if it gets lost. */
	internal var owner: ScreenFocus? by mutableStateOf(null)

	/** The page behind the rail and any overlay. */
	internal var page: ScreenFocus? = null

	val pace = KeyPace()

	/** Set by the shell. Moves focus to the selected rail item; returns false on screens without a rail. */
	var focusRail: () -> Boolean = { false }

	/** Moves focus from the rail back to where it was on the page. */
	fun focusPage(): Boolean = page?.restore() ?: false

	/** Releases ownership, so the next screen that opens takes focus. Call right before navigating. */
	fun release() {
		owner = null
	}

	/** The surface that is about to get focus back from an overlay. */
	internal var returning: ScreenFocus? = null

	/**
	 * Gives focus to [below], or to what is under it when several overlays close at once. A page that has taken the place of the one
	 * below could not take focus from the overlay, so it gets it now.
	 */
	internal fun giveBack(below: ScreenFocus?) {
		val target = generateSequence(below) { it.below }.firstOrNull { it.scope != null } ?: page
		returning = target
		target?.scope?.launch {
			returning = null
			if (owner == null) target.restore()
		}
	}
}

val LocalFocusHost = staticCompositionLocalOf { FocusHost() }

/** The focus state of the screen or overlay this content belongs to. */
val LocalScreenFocus = staticCompositionLocalOf<ScreenFocus?> { null }

/**
 * Focus state of one screen, overlay or the rail. It remembers the region that had focus, restores it when the user comes back,
 * and holds focus itself while there is nothing to focus yet, so keys keep working while content loads.
 */
@Stable
class ScreenFocus internal constructor(private val host: FocusHost, activeGroup: String?) {
	private val groups = LinkedHashMap<String, FocusGroup>()
	private val requester = FocusRequester()
	internal var scope: CoroutineScope? = null
	internal var view: View? = null

	/** What an overlay took focus from. */
	internal var below: ScreenFocus? = null

	/** Regions to enter on, in order of preference. */
	internal var entry: List<String> = emptyList()

	/** Id of the region that has, or last had, focus. */
	internal var activeGroup: String? by mutableStateOf(activeGroup)
		private set

	/** True while the screen holds focus itself because none of its regions can. */
	internal var isParked = false
		private set

	internal var hasFocus = false

	/** The cell the user has asked for before it was loaded. Forgotten as soon as focus moves anywhere else. */
	internal var awaited: AwaitedCell? = null

	/** Whether one of the regions has focus, as opposed to the screen itself while there is nothing to focus yet. */
	val hasActiveItem: Boolean get() = hasFocus && !isParked

	val isOwner: Boolean get() = host.owner === this

	/** Whether the region [id] had focus last. */
	fun isActive(id: String): Boolean = activeGroup == id

	internal fun attach(group: FocusGroup) {
		groups[group.id] = group
	}

	internal fun detach(group: FocusGroup) {
		if (groups[group.id] === group) groups.remove(group.id)
	}

	/** Moves focus into the region [id]. */
	fun focus(id: String): Boolean = groups[id]?.focus() ?: false

	/** Moves focus to whichever of [ids] is horizontally closest to the focused item, and there to the closest control. */
	fun focusNearest(vararg ids: String): Boolean {
		val from = activeGroup?.let(groups::get)?.bounds?.center?.x
		val candidates = ids.mapNotNull(groups::get).filter { it.canFocus }
		if (from == null) return candidates.firstOrNull()?.focus() ?: false
		val nearest = candidates.minByOrNull { group ->
			group.span?.let { (start, end) -> (start - from).coerceAtLeast(from - end).coerceAtLeast(0f) } ?: Float.MAX_VALUE
		}
		return nearest?.focusClosestTo(from) ?: false
	}

	/** Moves focus to where the user left off, or to the entry region on a first visit. */
	fun restore(): Boolean {
		host.owner = this
		awaited = null
		val remembered = activeGroup?.let(groups::get)
		if (remembered != null && remembered.focus()) return leavePark()
		if (entry.any { groups[it]?.focus() == true }) return leavePark()
		isParked = true
		return requester.requestFocus()
	}

	private fun leavePark(): Boolean {
		isParked = false
		return true
	}

	/** Forgets the remembered region and focuses the entry region, as a fresh visit would. */
	fun enter(): Boolean {
		activeGroup = null
		return restore()
	}

	internal fun claim(group: FocusGroup) {
		host.owner = this
		awaited = null
		isParked = false
		activeGroup = group.id
	}

	/** Moves focus to the cell of [group] it is waiting for, if that has loaded and focus is still on this screen. */
	internal fun focusAwaited(group: FocusGroup) {
		val index = awaited?.takeIf { isOwner && it.group === group }?.index ?: return
		// A list that turned out shorter has no such cell.
		if (index in group.keys.indices) group.keys[index]?.let(group::focus) else awaited = null
	}

	internal fun onGroupFocused(group: FocusGroup) {
		awaited = null
		if (host.owner == null) host.owner = this
		isParked = false
		activeGroup = group.id
	}

	internal fun onGroupChanged(group: FocusGroup, becameFocusable: Boolean, lostFocusedChild: Boolean) {
		if (!isOwner) return
		val waiting = isParked && becameFocusable && (group.id in entry || group.id == activeGroup)
		val orphaned = lostFocusedChild && activeGroup == group.id
		if (waiting || orphaned) scope?.launch { if (canRecoverFocus() && (isParked || !hasFocus || orphaned)) restore() }
	}

	internal fun onFocusChanged(focused: Boolean) {
		hasFocus = focused
		// The focused item left the screen: put focus back before the next key press.
		if (!focused && isOwner) scope?.launch { if (!hasFocus && canRecoverFocus()) restore() }
	}

	// Two fragments can coexist during a fade. Reclaiming focus from the incoming Compose view
	// makes both screens request it back indefinitely, starving the main thread.
	private fun canRecoverFocus(): Boolean {
		val hostView = view ?: return false
		if (!isOwner || !hostView.isAttachedToWindow) return false
		val focused = hostView.rootView.findFocus()
		return focused == null || focused === hostView
	}

	internal fun dispose() {
		if (host.owner === this) host.owner = null
		scope = null
		view = null
	}

	private var parkingFocused = false

	/** Android may pick any parking target when the player view disappears. Return to the remembered
	 * item once focus is back in this Compose view, without requesting it during the player's fade. */
	internal val parkingModifier: Modifier
		get() = Modifier.focusRequester(requester).onFocusChanged {
			parkingFocused = it.isFocused
			if (it.isFocused && !(isOwner && isParked)) scope?.launch {
				val target = host.owner ?: return@launch
				if (parkingFocused && target.canRecoverFocus()) target.restore()
			}
		}.focusable()
}

/** Remembers the focus state of a screen. [entry] lists the regions to focus on arrival, in order of preference. */
@Composable
fun rememberScreenFocus(vararg entry: String): ScreenFocus {
	val host = LocalFocusHost.current
	val scope = rememberCoroutineScope()
	val view = LocalView.current
	val focus = rememberSaveable(
		host,
		saver = Saver<ScreenFocus, String>(
			save = { it.activeGroup ?: "" },
			restore = { ScreenFocus(host, it.ifEmpty { null }) },
		),
	) { ScreenFocus(host, null) }
	SideEffect {
		focus.scope = scope
		focus.view = view
		focus.entry = entry.toList()
	}
	return focus
}

/** The surfaces that can own focus. */
enum class FocusLayer {
	/** A page. Takes focus on arrival unless the rail has it. */
	Page,

	/** The navigation rail. Never takes focus by itself. */
	Rail,

	/** A dialog or panel on top of a page. Takes focus from whatever has it and hands it back on closing. */
	Overlay,
}

/**
 * The root of a screen or overlay. It gives [content] a [ScreenFocus], takes focus on arrival and swallows every direction press
 * its regions leave unhandled, so focus can never jump somewhere the design does not intend.
 *
 * @param layer what kind of surface this is, which decides when it takes focus.
 * @param onMove handles presses no region handled, such as moves while nothing is focusable yet. Return true when handled.
 * @param onKey sees every other key first, for shortcuts such as MENU or typing on a hardware keyboard.
 */
@Composable
fun FocusScreen(
	focus: ScreenFocus,
	modifier: Modifier = Modifier,
	layer: FocusLayer = FocusLayer.Page,
	onMove: (Move) -> Boolean = { false },
	onKey: (KeyEvent) -> Boolean = { false },
	content: @Composable BoxScope.() -> Unit,
) {
	val host = LocalFocusHost.current
	val currentOnMove by rememberUpdatedState(onMove)
	val currentOnKey by rememberUpdatedState(onKey)
	val isPreview = LocalInspectionMode.current
	val direction = LocalLayoutDirection.current

	DisposableEffect(focus) {
		if (layer == FocusLayer.Overlay) focus.below = host.owner ?: host.page
		when (layer) {
			FocusLayer.Page -> host.page = focus
			FocusLayer.Overlay -> host.owner = focus
			FocusLayer.Rail -> Unit
		}
		onDispose {
			val hadFocus = focus.isOwner || host.returning === focus
			focus.dispose()
			if (host.page === focus) host.page = null
			if (hadFocus) host.giveBack(focus.below)
		}
	}
	LaunchedEffect(focus) {
		val takesFocus = when (layer) {
			// Leave focus in the rail when a page changes while the rail is focused.
			FocusLayer.Page -> host.owner == null
			FocusLayer.Overlay -> true
			FocusLayer.Rail -> false
		}
		if (!isPreview && takesFocus) focus.restore()
	}

	Box(
		modifier
			.fillMaxSize()
			.onPreviewKeyEvent { event ->
				when {
					!event.isDown -> false
					// Select held to open a dialog keeps repeating, and must not press what the dialog puts under it.
					event.isSelect -> event.nativeKeyEvent.repeatCount > 0
					else -> event.move != null && !host.pace.accept(event)
				}
			}
			.onKeyEvent { event ->
				val move = event.move
				when {
					move == null -> currentOnKey(event)
					event.isDown -> {
						// Only the page can leave for the rail, after all inner controls have had their turn.
						if (!currentOnMove(move) && layer == FocusLayer.Page && move.logical(direction) == Move.Left) {
							host.focusRail()
						}
						true
					}
					else -> true
				}
			}
			.onFocusChanged { focus.onFocusChanged(it.hasFocus) },
	) {
		// Beside the content, not around it: Compose uses BACK and select to move focus to a parent or into a child, before anything
		// else hears of the key.
		Box(Modifier.matchParentSize().then(focus.parkingModifier).testTag("screen:${layer.name.lowercase()}"))
		CompositionLocalProvider(LocalScreenFocus provides focus) { content() }
	}
}
