package app.crackflix.tv.ui.shell

import android.os.Build
import androidx.activity.compose.LocalOnBackPressedDispatcherOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.focus.FocusHost
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px

/** Holds the dialogs and panels that cover the whole window, including the rail and the clock. */
@Stable
class OverlayHost {
	internal class Entry(val dimsPage: Boolean, val content: @Composable BoxScope.() -> Unit)

	internal val entries = mutableStateListOf<Entry>()

	/** Whether anything is open on top of the page. */
	val isOpen: Boolean get() = entries.isNotEmpty()
}

val LocalOverlayHost = staticCompositionLocalOf<OverlayHost?> { null }

/**
 * Shows [content] above everything in the window for as long as this stays in the composition, in the theme of the place it is
 * opened from.
 *
 * @param dimsPage blurs and dims what is behind it. Player panels turn this off so the video stays visible.
 */
@Composable
fun Overlay(dimsPage: Boolean = true, content: @Composable BoxScope.() -> Unit) {
	val host = checkNotNull(LocalOverlayHost.current) { "Overlay needs a CrackflixWindow around it" }
	val current by rememberUpdatedState(content)
	val appearance by rememberUpdatedState(CrackflixTheme.appearance)
	DisposableEffect(host, dimsPage) {
		val entry = OverlayHost.Entry(dimsPage) { CrackflixTheme(appearance) { current() } }
		host.entries += entry
		onDispose { host.entries -= entry }
	}
}

/**
 * The root of everything Crackflix draws: owns focus for the window and shows overlays and messages above [content]. Screens with
 * the rail use [CrackflixShell], which includes it.
 *
 * @param background fill of the window. The player uses [Color.Transparent] to keep the video behind it visible.
 */
@Composable
fun CrackflixWindow(
	modifier: Modifier = Modifier,
	background: Color = CrackflixTheme.colors.ground,
	content: @Composable BoxScope.() -> Unit,
) {
	val focusHost = remember { FocusHost() }
	val overlayHost = remember { OverlayHost() }
	val messageHost = remember { MessageHost() }
	val colors = CrackflixTheme.colors
	val back = LocalOnBackPressedDispatcherOwner.current?.onBackPressedDispatcher

	CompositionLocalProvider(
		LocalFocusHost provides focusHost,
		LocalOverlayHost provides overlayHost,
		LocalMessageHost provides messageHost,
	) {
		// Editors get the first chance at Backspace. An unhandled keyboard Back goes through the
		// same dispatcher as the remote, including when a dialog or the player owns focus.
		Box(modifier.fillMaxSize().background(background).onKeyEvent { event ->
			if (back == null || (event.key != Key.Escape && event.key != Key.Backspace)) return@onKeyEvent false
			if (event.isDown && event.nativeKeyEvent.repeatCount == 0) back.onBackPressed()
			true
		}) {
			val dimmed = overlayHost.entries.any { it.dimsPage }
			Box(
				Modifier
					.fillMaxSize()
					.then(if (dimmed && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Modifier.blur(9.px) else Modifier)
					.then(if (overlayHost.isOpen) Modifier.semantics { hideFromAccessibility() } else Modifier),
				content = content,
			)
			if (dimmed) Box(Modifier.fillMaxSize().background(colors.scrim))
			overlayHost.entries.forEach { entry -> key(entry) { entry.content(this) } }
			MessageBar(messageHost)
		}
	}
}
