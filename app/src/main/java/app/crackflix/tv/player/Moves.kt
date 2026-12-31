package app.crackflix.tv.player

import kotlin.math.abs

/**
 * Takes the player to other positions, one after the other. It ignores a move that comes while it is busy with another, whether that
 * was started here or by another device. Of several that come in the meantime only the last one counts.
 */
internal class Moves(private val playback: Playback) {
	private class Move(val target: Long, val start: (Long) -> Unit) {
		var attempts = 0
	}

	private var current: Move? = null
	private var next: Move? = null

	/** Plays on from [target]. */
	fun seek(target: Long) = start(Move(target, playback::seek))

	/** The same for the end of a part that is skipped. At the end of the item it finishes this. */
	fun skip(target: Long) = start(Move(target, playback::skipTo))

	private fun start(move: Move) {
		if (current == null) {
			begin(move)
		} else {
			next = move
			// It does not get anywhere while it is paused.
			if (playback.isPaused) playback.play()
		}
	}

	private fun begin(move: Move) {
		current = move
		move.attempts++
		move.start(move.target)
	}

	/** The picture moves again, so the player is where it was sent, unless it ignored that. */
	fun arrived() {
		val move = current ?: return
		val isElsewhere = abs(playback.position - move.target) > Tolerance && move.attempts < MaxAttempts
		val following = next ?: move.takeIf { isElsewhere }
		reset()
		following?.let(::begin)
	}

	/** Forgets everything, for another item. */
	fun reset() {
		current = null
		next = null
	}

	private companion object {
		/** Streams that are converted can only start at certain points. */
		const val Tolerance = 10_000L
		const val MaxAttempts = 2
	}
}
