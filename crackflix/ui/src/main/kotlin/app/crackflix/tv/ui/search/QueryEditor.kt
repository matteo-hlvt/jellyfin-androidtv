package app.crackflix.tv.ui.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.utf16CodePoint
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.isSelect

/**
 * The text of a search field and the place of its caret. It is edited right here, so fast typing never waits for the app to hand
 * the text back.
 */
@Stable
internal class QueryEditor(text: String, caret: Int = text.length) {
	var text by mutableStateOf(text)
		private set

	/** Index in [text] before which the next character goes. */
	var caret by mutableIntStateOf(caret.coerceIn(0, text.length))
		private set

	var onChange: (String) -> Unit = {}

	/** Texts that were reported and have not come back yet. */
	private val reported = ArrayDeque<String>()

	fun insert(characters: String) = change(text.replaceRange(caret, caret, characters), caret + characters.length)

	/** Deletes the character before the caret. */
	fun delete() {
		if (caret == 0) return
		val start = text.offsetByCodePoints(caret, -1)
		change(text.removeRange(start, caret), start)
	}

	/** Deletes the character after the caret. */
	fun deleteForward() {
		if (caret == text.length) return
		change(text.removeRange(caret, text.offsetByCodePoints(caret, 1)), caret)
	}

	fun clear() = replace("")

	fun replace(value: String) = change(value, value.length)

	fun moveCaret(step: Int) {
		val position = if (step < 0) caret > 0 else caret < text.length
		if (position) caret = text.offsetByCodePoints(caret, step)
	}

	fun moveCaretTo(index: Int) {
		caret = index.coerceIn(0, text.length)
	}

	/** Takes over [value] from the app, unless it only confirms something typed earlier. */
	fun receive(value: String) {
		when (value) {
			text -> reported.clear()
			in reported -> while (reported.removeFirst() != value) Unit
			else -> {
				reported.clear()
				text = value
				caret = value.length
			}
		}
	}

	private fun change(value: String, position: Int) {
		if (value != text) {
			text = value
			reported += value
			onChange(value)
		}
		caret = position
	}

	companion object {
		val Saver = listSaver<QueryEditor, Any>(
			save = { listOf(it.text, it.caret) },
			restore = { QueryEditor(it[0] as String, it[1] as Int) },
		)
	}
}

@Composable
internal fun rememberQueryEditor(query: String, onQueryChange: (String) -> Unit): QueryEditor {
	val editor = rememberSaveable(saver = QueryEditor.Saver) { QueryEditor(query) }
	SideEffect { editor.onChange = onQueryChange }
	LaunchedEffect(editor, query) { editor.receive(query) }
	return editor
}

/**
 * Lets a hardware keyboard type into [editor] wherever focus is on the page, and repeats the keys of the grid that may be held.
 * It has to sit outside the screen's own key handling, which drops the repeats of a held select key.
 */
@Composable
internal fun Modifier.typing(editor: QueryEditor, keys: FocusGroup): Modifier {
	val repeat = remember { KeyRepeat() }
	return onPreviewKeyEvent { event ->
		if (event.isSelect) {
			val held = SearchKey.byId(keys.focusedKey)?.takeIf { it.repeats } ?: return@onPreviewKeyEvent false
			if (event.isDown && repeat.accept(event)) held.press(editor)
			true
		} else {
			event.isDown && editor.type(event)
		}
	}
}

private fun QueryEditor.type(event: KeyEvent): Boolean {
	when (event.key) {
		Key.Backspace -> delete()
		Key.Delete -> deleteForward()
		Key.MoveHome -> moveCaretTo(0)
		Key.MoveEnd -> moveCaretTo(text.length)
		else -> {
			val code = event.utf16CodePoint
			if (code < ' '.code || event.isCtrlPressed || event.isAltPressed || event.isMetaPressed) return false
			insert(String(Character.toChars(code)))
		}
	}
	return true
}

/** Slows the repeats of a held key down to a pace at which one can still stop at the right character. */
private class KeyRepeat {
	private var last = 0L

	fun accept(event: KeyEvent): Boolean {
		val native = event.nativeKeyEvent
		if (native.repeatCount > 0 && native.eventTime - last < Interval) return false
		last = native.eventTime
		return true
	}

	private companion object {
		const val Interval = 80L
	}
}
