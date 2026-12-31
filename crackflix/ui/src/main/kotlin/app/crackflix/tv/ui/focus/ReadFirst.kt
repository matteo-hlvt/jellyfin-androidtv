package app.crackflix.tv.ui.focus

import android.os.SystemClock
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyInputModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.platform.InspectorInfo
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * For questions that start on an answer with consequences. Select counts only once the question has been on screen for a
 * moment: an earlier press was the second half of a double press, or meant for whatever was there before. All other keys work at once.
 *
 * @param question starts the moment anew when it changes.
 */
internal fun Modifier.readFirst(question: Any?): Modifier = this then ReadFirstElement(question)

/** Nobody reads a question and answers it in less than this. */
private const val ReadingTime = 500L

private data class ReadFirstElement(val question: Any?) : ModifierNodeElement<ReadFirstNode>() {
	override fun create() = ReadFirstNode(question)

	override fun update(node: ReadFirstNode) = node.update(question)

	override fun InspectorInfo.inspectableProperties() {
		name = "readFirst"
		properties["question"] = question
	}
}

private class ReadFirstNode(private var question: Any?) : Modifier.Node(), KeyInputModifierNode {
	/** When the question was first on screen. On a slow television that is long after it was asked. */
	private var shownAt: Long? = null
	private var showing: Job? = null

	override fun onAttach() = awaitShown()

	fun update(question: Any?) {
		if (question == this.question) return
		this.question = question
		awaitShown()
	}

	private fun awaitShown() {
		shownAt = null
		showing?.cancel()
		showing = coroutineScope.launch {
			// The next frame begins once this one has been drawn.
			withFrameMillis { shownAt = SystemClock.uptimeMillis() }
		}
	}

	override fun onPreKeyEvent(event: KeyEvent): Boolean = event.isDown && event.isSelect && !isRead(event)

	/** Goes by when the key was pressed, because presses wait while the television is busy. Not all remotes tell. */
	private fun isRead(event: KeyEvent): Boolean {
		val pressedAt = event.nativeKeyEvent.eventTime.takeIf { it > 0 } ?: SystemClock.uptimeMillis()
		return shownAt.let { it != null && pressedAt - it >= ReadingTime }
	}

	override fun onKeyEvent(event: KeyEvent) = false
}
