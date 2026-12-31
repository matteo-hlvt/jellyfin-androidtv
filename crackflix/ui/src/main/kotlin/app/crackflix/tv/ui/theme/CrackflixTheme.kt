package app.crackflix.tv.ui.theme

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Density

/** Look-and-feel choices a profile makes in Settings → Appearance. */
@Immutable
data class CrackflixAppearance(
	val light: Boolean = false,
	val accent: CrackflixAccent = CrackflixAccent.Aurora,
	/** Tints the page with colour sampled from the artwork. */
	val ambientLight: Boolean = true,
	/** Shows watched ticks and unwatched counts on posters. */
	val watchedIndicators: Boolean = true,
	/** Replaces scale and slides with short fades. */
	val reduceMotion: Boolean = false,
	/** Posters per row in the library grids. */
	val postersPerRow: Int = 8,
)

private val LocalAppearance = staticCompositionLocalOf { CrackflixAppearance() }
private val LocalColors = staticCompositionLocalOf { CrackflixColors.Dark }

/** Largest system font scale the fixed television layouts can absorb without clipping. */
private const val MaxFontScale = 1.1f

/** Focus scrolling is driven by the pivot containers, so the default bring-into-view behaviour is switched off. */
@OptIn(ExperimentalFoundationApi::class)
private val NoAutomaticScroll = object : BringIntoViewSpec {
	override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float) = 0f
}

object CrackflixTheme {
	val colors: CrackflixColors
		@Composable @ReadOnlyComposable
		get() = LocalColors.current

	val appearance: CrackflixAppearance
		@Composable @ReadOnlyComposable
		get() = LocalAppearance.current
}

/**
 * Applies the Crackflix look and maps 1920 design pixels onto the window width, so the layout is identical on every television.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CrackflixTheme(appearance: CrackflixAppearance = CrackflixAppearance(), content: @Composable () -> Unit) {
	val windowWidth = LocalWindowInfo.current.containerSize.width
	val system = LocalDensity.current
	val density = remember(windowWidth, system) {
		Density(
			density = if (windowWidth > 0) windowWidth * DesignDensity / DesignWidth else system.density,
			fontScale = system.fontScale.coerceIn(1f, MaxFontScale),
		)
	}

	CompositionLocalProvider(
		LocalAppearance provides appearance,
		LocalColors provides if (appearance.light) CrackflixColors.Light else CrackflixColors.Dark,
		LocalDensity provides density,
		LocalBringIntoViewSpec provides NoAutomaticScroll,
		LocalOverscrollFactory provides null,
		content = content,
	)
}
