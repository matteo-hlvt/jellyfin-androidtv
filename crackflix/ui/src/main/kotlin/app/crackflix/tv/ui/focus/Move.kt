package app.crackflix.tv.ui.focus

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.LayoutDirection

/** A press on the D-pad. */
enum class Move { Up, Down, Left, Right }

/** Logical Left goes towards the rail, which is on the right in mirrored layouts. */
internal fun Move.logical(direction: LayoutDirection): Move = when {
	direction != LayoutDirection.Rtl -> this
	this == Move.Left -> Move.Right
	this == Move.Right -> Move.Left
	else -> this
}

/** The D-pad direction of this event, or null for any other key. */
val KeyEvent.move: Move?
	get() = when (key) {
		Key.DirectionUp -> Move.Up
		Key.DirectionDown -> Move.Down
		Key.DirectionLeft -> Move.Left
		Key.DirectionRight -> Move.Right
		else -> null
	}

internal val KeyEvent.isDown: Boolean get() = type == KeyEventType.KeyDown

/** Whether this is a select press: the D-pad centre button or Enter. */
val KeyEvent.isSelect: Boolean
	get() = key == Key.DirectionCenter || key == Key.Enter || key == Key.NumPadEnter
