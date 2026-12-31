package app.crackflix.tv.ui.shell

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.platform.LocalAccessibilityManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlinx.coroutines.delay

/** Shows short confirmations and failures at the bottom of the window. They never take focus. The newest one wins. */
@Stable
class MessageHost {
	internal class Message(val text: String, val isFailure: Boolean)

	internal var current by mutableStateOf<Message?>(null)

	fun show(text: String, isFailure: Boolean = false) {
		current = Message(text, isFailure)
	}
}

val LocalMessageHost = staticCompositionLocalOf { MessageHost() }

private const val MessageMillis = 4_000L

@Composable
internal fun BoxScope.MessageBar(host: MessageHost) {
	val current = host.current
	val accessibility = LocalAccessibilityManager.current
	LaunchedEffect(current) {
		if (current != null) {
			delay(accessibility?.calculateRecommendedTimeoutMillis(MessageMillis, containsIcons = true, containsText = true) ?: MessageMillis)
			host.current = null
		}
	}

	// Keeps the last message in place while it fades out.
	var shown by remember { mutableStateOf(current) }
	if (current != null) shown = current
	AnimatedVisibility(
		visible = current != null,
		modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 92.px),
		enter = fadeIn(tween(160)),
		exit = fadeOut(tween(160)),
	) {
		val message = shown ?: return@AnimatedVisibility
		val colors = CrackflixTheme.colors
		val shape = RoundedCornerShape(16.px)
		Row(
			Modifier
				.widthIn(max = 1000.px)
				.semantics { liveRegion = LiveRegionMode.Polite }
				.dropShadow(shape, cssShadow(y = 24, blur = 60, color = colors.shadow.copy(alpha = .5f)))
				.background(colors.modal, shape)
				.border(1.px, colors.lift(.14f), shape)
				.padding(horizontal = 26.px, vertical = 19.px),
			horizontalArrangement = Arrangement.spacedBy(14.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (message.isFailure) Icon(CrackflixIcons.CircleAlert, 22.px, tint = colors.chip(ChipTone.Red).text)
			else Icon(CrackflixIcons.CircleCheck, 22.px, tint = colors.chip(ChipTone.Green).text)
			Text(message.text, rubik(500, 18, 1.35), maxLines = 2)
		}
	}
}
