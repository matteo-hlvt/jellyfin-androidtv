package app.crackflix.tv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.innerShadow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.LocalFixedTime
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay

/** Size of one box of a code, including its hairline. */
internal enum class CodeBoxSize(val width: Int, val height: Int, val radius: Int, val gap: Int, val text: Int) {
	/** The Quick Connect page. */
	Large(64, 78, 12, 9, 36),

	/** The card on the profiles page. */
	Small(40, 48, 9, 6, 22),
}

/**
 * A Quick Connect code with every character in a box of its own. Longer codes get narrower boxes, so they take little more room
 * than the usual six.
 *
 * @param code the characters, or null for empty boxes while there is no valid code.
 */
@Composable
internal fun CodeBoxes(code: String?, size: CodeBoxSize, modifier: Modifier = Modifier, length: Int = code?.length ?: DefaultCodeLength) {
	val colors = CrackflixTheme.colors
	val room = DefaultCodeLength * (size.width + size.gap) - size.gap
	val width = minOf(size.width, (room + size.gap) / length.coerceAtLeast(1) - size.gap)
	val style = mono(500, if (width == size.width) size.text.toFloat() else width * .56f)
	val shape = RoundedCornerShape(size.radius.px)
	// A code is entered in the order it is shown, whatever the direction of the language.
	CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
		Row(modifier, horizontalArrangement = Arrangement.spacedBy(size.gap.px)) {
			repeat(length) { index ->
				Box(
					Modifier
						.size(width.px, size.height.px)
						.background(colors.lift(if (code == null) .05f else .09f), shape)
						.border(1.px, colors.lift(if (code == null) .09f else .16f), shape)
						.innerShadow(shape, cssShadow(y = 1, color = colors.lift(if (code == null) .04f else .1f))),
					contentAlignment = Alignment.Center,
				) {
					if (code != null) Text(code[index].toString(), style)
				}
			}
		}
	}
}

/**
 * The time left until [end], updated once per second. Read it as late as possible: everything that reads it is redrawn every second.
 * Null when [end] is.
 */
@Composable
internal fun rememberTimeLeft(end: Instant?): State<Duration?> {
	val fixedTime = LocalFixedTime.current
	fun timeLeft() = end?.let { Duration.between(fixedTime?.toInstant() ?: Instant.now(), it).coerceAtLeast(Duration.ZERO) }
	val state = remember(end, fixedTime) { mutableStateOf(timeLeft()) }
	LaunchedEffect(state) {
		while (state.value?.isZero == false) {
			// Wait for the moment the seconds change.
			delay(state.value!!.toMillis() % 1_000 + 1)
			state.value = timeLeft()
		}
	}
	return state
}

/** The remaining time as "4:52", rounded up so it reaches 0:00 only when the code is gone. */
internal fun formatTimeLeft(time: Duration): String {
	val seconds = (time.toMillis() + 999) / 1_000
	return "%d:%02d".format(seconds / 60, seconds % 60)
}

/** The bar and label with the remaining time of a code. */
@Composable
internal fun CodeExpiry(timeLeft: State<Duration?>, lifetime: Duration?, modifier: Modifier = Modifier) {
	Row(modifier.height(13.px), Arrangement.spacedBy(14.px), Alignment.CenterVertically) {
		if (lifetime != null && !lifetime.isZero) ExpiryBar(timeLeft, lifetime, Modifier.weight(1f))
		ExpiryLabel(timeLeft)
	}
}

@Composable
private fun ExpiryBar(timeLeft: State<Duration?>, lifetime: Duration, modifier: Modifier) {
	val left = timeLeft.value ?: return
	ProgressBar(left.toMillis().toFloat() / lifetime.toMillis(), modifier, height = 4)
}

@Composable
private fun ExpiryLabel(timeLeft: State<Duration?>) {
	val left = timeLeft.value ?: return
	Text(
		stringResource(R.string.crackflix_login_code_expires, formatTimeLeft(left)).uppercase(),
		mono(400, 13, 1, .08),
		color = CrackflixTheme.colors.ink(.5f),
	)
}
