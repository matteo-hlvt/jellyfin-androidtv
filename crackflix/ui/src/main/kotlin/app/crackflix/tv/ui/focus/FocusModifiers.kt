package app.crackflix.tv.ui.focus

import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.focus.FocusProperties
import androidx.compose.ui.focus.FocusPropertiesModifierNode
import androidx.compose.ui.focus.FocusRequesterModifierNode
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.focus.requestFocus
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.node.LayoutAwareModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.requireLayoutDirection
import androidx.compose.ui.platform.InspectorInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.launch

/**
 * Lets [group] handle direction presses for the content inside this modifier.
 *
 * @param onExit called when a press would leave the group. Return true once focus has moved elsewhere; return false to let the
 * press continue to the enclosing group, or to end there when nothing else handles it.
 */
fun Modifier.focusGroup(group: FocusGroup, layout: FocusLayout, onExit: (Move) -> Boolean = { false }): Modifier =
	this then group.slot then FocusGroupElement(group, layout, onExit)

/**
 * Marks a control as the child [key] of [group]. Combine it with [pressable], or with a modifier of your own that is focusable.
 */
fun Modifier.focusItem(group: FocusGroup, key: String): Modifier =
	this then FocusItemElement(group, key, null) then Modifier.testTag("${group.id}:$key")

/** Marks a nested group as the child [key] of [parent]: focusing that child focuses [child], and the parent tracks its focus. */
fun Modifier.focusItem(parent: FocusGroup, key: String, child: FocusGroup): Modifier =
	this then FocusItemElement(parent, key, child)

/**
 * Makes a control respond to select presses and to touch or pointer input. Focus is drawn by the component, so there is no
 * default indication.
 */
@Composable
fun Modifier.pressable(
	enabled: Boolean = true,
	role: Role? = Role.Button,
	label: String? = null,
	onLongPress: (() -> Unit)? = null,
	onPress: () -> Unit,
): Modifier = combinedClickable(
	interactionSource = null,
	indication = null,
	enabled = enabled,
	role = role,
	onClickLabel = label,
	onLongClick = onLongPress,
	onClick = onPress,
)

private data class FocusGroupElement(
	val group: FocusGroup,
	val layout: FocusLayout,
	val onExit: (Move) -> Boolean,
) : ModifierNodeElement<FocusGroupNode>() {
	override fun create() = FocusGroupNode(group, layout, onExit)

	override fun update(node: FocusGroupNode) = node.update(group, layout, onExit)

	override fun InspectorInfo.inspectableProperties() {
		name = "focusGroup"
		properties["group"] = group.id
	}
}

private class FocusGroupNode(
	private var group: FocusGroup,
	private var layout: FocusLayout,
	private var onExit: (Move) -> Boolean,
) : Modifier.Node(), KeyInputModifierNode, LayoutAwareModifierNode {
	private var coordinates: LayoutCoordinates? = null
	private val span: () -> Rect? = { coordinates?.takeIf { it.isAttached }?.boundsInRoot() }

	fun update(group: FocusGroup, layout: FocusLayout, onExit: (Move) -> Boolean) {
		if (this.group !== group) this.group.containerBounds = null
		this.group = group
		this.layout = layout
		this.onExit = onExit
		group.containerBounds = span
	}

	override fun onAttach() {
		group.containerBounds = span
	}

	override fun onDetach() {
		if (group.containerBounds === span) group.containerBounds = null
	}

	override fun onPlaced(coordinates: LayoutCoordinates) {
		this.coordinates = coordinates
	}

	override fun onPreKeyEvent(event: KeyEvent) = false

	override fun onKeyEvent(event: KeyEvent): Boolean {
		val move = event.move ?: return false
		if (!event.isDown) return false
		return group.move(move, layout, requireLayoutDirection() == LayoutDirection.Rtl) || onExit(move)
	}
}

private data class FocusItemElement(
	val group: FocusGroup,
	val key: String,
	val child: FocusGroup?,
) : ModifierNodeElement<FocusItemNode>() {
	override fun create() = FocusItemNode(group, key, child)

	override fun update(node: FocusItemNode) = node.update(group, key, child)

	override fun InspectorInfo.inspectableProperties() {
		name = "focusItem"
		properties["group"] = group.id
		properties["key"] = key
	}
}

private class FocusItemNode(
	private var group: FocusGroup,
	private var key: String,
	private var child: FocusGroup?,
) : Modifier.Node(), FocusTarget, FocusRequesterModifierNode, FocusEventModifierNode, FocusPropertiesModifierNode, LayoutAwareModifierNode {
	private var coordinates: LayoutCoordinates? = null
	private var hasFocus = false

	override val canFocus: Boolean get() = child?.canFocus ?: true

	override val bounds: Rect? get() = child?.bounds ?: coordinates?.takeIf { it.isAttached }?.boundsInRoot()

	override fun focus(): Boolean = isAttached && (child?.focus() ?: requestFocus())

	fun update(group: FocusGroup, key: String, child: FocusGroup?) {
		if (group === this.group && key == this.key && child === this.child) return
		this.group.detach(this.key, this)
		if (hasFocus) this.group.onChildFocusChanged(this.key, false)
		this.group = group
		this.key = key
		this.child = child
		group.attach(key, this)
		if (hasFocus) group.onChildFocusChanged(key, true) else focusIfPending()
	}

	override fun onAttach() {
		group.attach(key, this)
		focusIfPending()
	}

	override fun onDetach() {
		group.detach(key, this)
		if (hasFocus) {
			hasFocus = false
			group.onChildFocusChanged(key, false)
		}
	}

	private fun focusIfPending() {
		if (group.isPending(key)) coroutineScope.launch { if (group.isPending(key)) focus() }
	}

	override fun onFocusEvent(focusState: FocusState) {
		if (hasFocus == focusState.hasFocus) return
		hasFocus = focusState.hasFocus
		group.onChildFocusChanged(key, hasFocus)
	}

	override fun applyFocusProperties(focusProperties: FocusProperties) {
		// Remote controls must work even when the device reports touch mode, where clickables are not focusable by default.
		if (child == null) focusProperties.canFocus = true
	}

	override fun onPlaced(coordinates: LayoutCoordinates) {
		this.coordinates = coordinates
	}
}
