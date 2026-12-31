package app.crackflix.tv.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.isSelect
import app.crackflix.tv.ui.focus.move

/** What the overlay offers next to the controls. Only one is shown at a time. */
internal sealed interface PlayerPrompt {
	data class Skip(val segment: PlayerSegment) : PlayerPrompt

	data class Next(val upNext: UpNext) : PlayerPrompt
}

/**
 * What is open on top of the video, and what the remote does with it. The overlay passes every key it receives to [onKeyEvent];
 * the app can call the same function for keys that arrive while the overlay does not have focus.
 */
@Stable
class PlayerController internal constructor() {
	internal var state: PlayerState by mutableStateOf(PlayerState(title = "", status = PlayerStatus.Loading))
	internal var timeline: PlayerTimeline = PlayerTimeline(position = { 0 }, duration = { null })
	internal var actions: PlayerActions = PlayerActions()
	internal var isRtl = false

	/** Whether the controls are shown. */
	var isVisible: Boolean by mutableStateOf(false)
		private set

	/** Whether the settings panel is open, possibly behind one of its lists. */
	internal var isSettingsOpen: Boolean by mutableStateOf(false)
		private set

	/** The setting whose choices are open. */
	internal var openChoices: PlayerSetting? by mutableStateOf(null)
		private set

	/** Whether a panel has the keys. */
	val isPanelOpen: Boolean get() = isSettingsOpen || openChoices != null

	/** Where a seek is going, shown instead of the position until playback has arrived there. */
	internal var seekTarget: Long? by mutableStateOf(null)
		private set

	/** Whether [seekTarget] is set, for readers that do not follow it. */
	internal val isSeeking: Boolean by derivedStateOf { seekTarget != null }

	/** The direction key that is held to seek. */
	private var seekKey: Key? by mutableStateOf(null)
	private var seekRepeats = 0

	internal val isSeekHeld: Boolean get() = seekKey != null

	/** Changes with every seek that was handed to the app. */
	internal var seekCount: Int by mutableIntStateOf(0)
		private set

	/** Changes with every key press, which restarts the timeout of the controls. */
	internal var inputCount: Int by mutableIntStateOf(0)
		private set

	private var dismissed: String? by mutableStateOf(null)

	/** Keys whose press was handled here, so their release is not taken for the end of a press on whatever has focus by then. */
	private val handledKeys = mutableSetOf<Key>()

	private val isModal: Boolean get() = isPanelOpen || state.isAskingToContinue || !state.isPlayable

	private val offered: PlayerPrompt?
		get() = state.upNext?.let(PlayerPrompt::Next) ?: state.segment?.let(PlayerPrompt::Skip)

	internal val prompt: PlayerPrompt?
		get() = offered?.takeIf { state.isPlayable && it.id != dismissed }

	private val PlayerPrompt.id: String
		get() = when (this) {
			is PlayerPrompt.Skip -> "segment:${segment.id}"
			is PlayerPrompt.Next -> "next:${upNext.id}"
		}

	/** Shows the controls and restarts their timeout. */
	fun show() {
		inputCount++
		isVisible = true
	}

	fun hide() {
		isVisible = false
	}

	/** Opens the settings panel. Does nothing while there is nothing to set. */
	fun openSettings() {
		if (!state.isPlayable || state.settings.none { it.enabled }) return
		openChoices = null
		isSettingsOpen = true
	}

	/** Opens the choices of [setting] directly, such as the subtitle tracks. Does nothing when it has none. */
	fun openChoices(setting: PlayerSetting) {
		if (!state.isPlayable || state.setting(setting)?.control !is SettingControl.Choices) return
		openChoices = setting
		actions.onOpenChoices(setting)
	}

	/** Closes every panel. */
	fun closePanels() {
		isSettingsOpen = false
		openChoices = null
	}

	/** Returns from a list of choices to where it was opened from, or closes the settings panel. */
	internal fun closePanel() {
		if (openChoices != null) openChoices = null else isSettingsOpen = false
	}

	internal fun dismissPrompt() {
		val prompt = prompt ?: return
		dismissed = prompt.id
		if (prompt is PlayerPrompt.Next) actions.onDismissUpNext()
	}

	/** Brings the overlay in line with a new [state]: closes what it no longer offers and forgets dismissals that are over. */
	internal fun onStateChanged() {
		val open = openChoices
		if (!state.isPlayable) {
			closePanels()
			cancelSeek()
			isVisible = false
		} else if (open != null && state.setting(open)?.control !is SettingControl.Choices) {
			openChoices = null
		}
		if (offered?.id != dismissed) dismissed = null
	}

	internal fun togglePlayPause() {
		if (state.isPaused) actions.onPlay() else actions.onPause()
	}

	/** Moves by [delta] at once. Presses in quick succession add up, even when playback has not caught up yet. */
	internal fun seekBy(delta: Long) {
		if (!state.canSeek) return
		moveTarget(delta)
		commitSeek()
	}

	private fun moveTarget(delta: Long) {
		val end = timeline.duration()?.let { (it - EndMargin).coerceAtLeast(0) } ?: Long.MAX_VALUE
		seekTarget = ((seekTarget ?: timeline.position()) + delta).coerceIn(0, end)
	}

	/** Hands the seek to the app and lets go of the key. */
	internal fun commitSeek() {
		seekKey = null
		val target = seekTarget ?: return
		seekCount++
		actions.onSeek(target)
	}

	internal fun cancelSeek() {
		seekKey = null
		seekTarget = null
	}

	/** Playback has arrived at the target. */
	internal fun finishSeek() {
		if (!isSeekHeld) seekTarget = null
	}

	/** Seeks with a direction key: a tap moves by the skip distance, holding it goes faster and faster until it is released. */
	internal fun onSeekPress(event: KeyEvent): Boolean {
		val move = event.move
		if (!state.canSeek || (move != Move.Left && move != Move.Right)) return false
		val isForward = (move == Move.Right) != isRtl
		if (seekKey != event.key) {
			seekKey = event.key
			seekRepeats = 0
			moveTarget(if (isForward) state.seekForward else -state.seekBack)
		} else {
			seekRepeats++
			val step = heldSeekStep(seekRepeats, timeline.duration())
			moveTarget(if (isForward) step else -step)
		}
		handledKeys += event.key
		return true
	}

	/**
	 * Handles a key of the remote and returns whether it did. Media keys work in every state and act once per press. Directions and
	 * select are handled here only while the controls are hidden; otherwise they belong to the focused control.
	 */
	fun onKeyEvent(event: KeyEvent): Boolean {
		if (event.type == KeyEventType.KeyUp) {
			if (event.key == seekKey) if (event.nativeKeyEvent.isCanceled) cancelSeek() else commitSeek()
			return handledKeys.remove(event.key)
		}
		if (event.type != KeyEventType.KeyDown) return false
		inputCount++
		val isRepeat = event.nativeKeyEvent.repeatCount > 0
		val isHandled = onMediaKey(event.key, isRepeat) || !isModal && !isVisible && onHiddenKey(event)
		if (isHandled) handledKeys += event.key else handledKeys -= event.key
		return isHandled
	}

	private fun onHiddenKey(event: KeyEvent): Boolean = when {
		event.move == Move.Left || event.move == Move.Right -> {
			if (!onSeekPress(event)) show()
			true
		}
		event.move == Move.Down && prompt != null -> {
			dismissPrompt()
			true
		}
		event.isSelect && prompt != null -> false
		event.move != null || event.isSelect -> {
			show()
			true
		}
		else -> false
	}

	private fun onMediaKey(key: Key, isRepeat: Boolean): Boolean {
		val press: () -> Unit = when (key) {
			Key.MediaPlayPause, Key.HeadsetHook -> ({ if (isPlaying) actions.onPause() else resume() })
			Key.MediaPlay -> ({ if (!isPlaying) resume() })
			Key.MediaPause -> ({ if (isPlaying) actions.onPause() })
			Key.MediaStop -> actions.onStop
			Key.MediaNext -> ({ if (state.hasNext) actions.onNext() })
			Key.MediaPrevious -> ({ if (state.hasPrevious) actions.onPrevious() })
			Key.MediaFastForward, Key.MediaSkipForward, Key.MediaStepForward -> ({ if (state.isPlayable) seekBy(state.seekForward) })
			Key.MediaRewind, Key.MediaSkipBackward, Key.MediaStepBackward -> ({ if (state.isPlayable) seekBy(-state.seekBack) })
			Key.Captions -> ({ toggleChoices(PlayerSetting.Subtitles) })
			Key.MediaAudioTrack -> ({ toggleChoices(PlayerSetting.Audio) })
			Key.Info -> ({ if (!isModal) if (isVisible) hide() else show() })
			Key.Menu, Key.Settings -> ({ if (isPanelOpen) closePanels() else if (!isModal) openSettings() })
			else -> return false
		}
		if (!isRepeat) press()
		return true
	}

	private val isPlaying: Boolean get() = state.isPlayable && !state.isPaused && !state.isAskingToContinue

	/** Continues with whatever the current screen offers as its main action. */
	private fun resume() = when {
		state.failure != null -> if (state.failure?.action != null) actions.onRetry() else Unit
		state.isAskingToContinue -> actions.onContinue()
		state.status == PlayerStatus.Ended -> if (state.upNext != null) actions.onPlayNext() else actions.onRestart()
		else -> actions.onPlay()
	}

	private fun toggleChoices(setting: PlayerSetting) {
		if (openChoices == setting) closePanels() else if (!state.isAskingToContinue) openChoices(setting)
	}

	/** One press of BACK undoes one thing: a panel, a seek, an offer, the controls, and finally the player itself. */
	internal fun onBack(isPromptFocused: Boolean) = when {
		isPanelOpen -> closePanel()
		isSeekHeld -> cancelSeek()
		prompt != null && (isPromptFocused || !isVisible) -> dismissPrompt()
		isVisible -> hide()
		else -> actions.onLeave()
	}

	private companion object {
		/** Seeking stops just short of the end, so holding the key never finishes the title by accident. */
		const val EndMargin = 1_000L
	}
}

/** Remembers the [PlayerController] of one playback. */
@Composable
fun rememberPlayerController(): PlayerController = remember { PlayerController() }

/**
 * How far one repeat of a held key moves, in milliseconds. The pace grows while the key is held, up to a limit that depends on
 * [duration]: any title can be crossed in about twenty seconds, and short ones stay easy to aim in.
 */
internal fun heldSeekStep(repeats: Int, duration: Long?): Long {
	val limit = ((duration ?: UnknownDuration) / DurationPerGear).coerceIn(2, 16)
	return (1L + repeats / RepeatsPerGear).coerceAtMost(limit) * GearStep
}

private const val UnknownDuration = 40 * 60_000L
private const val DurationPerGear = 10 * 60_000L
private const val RepeatsPerGear = 8
private const val GearStep = 2_000L
