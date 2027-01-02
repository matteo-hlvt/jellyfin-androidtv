package app.crackflix.tv.ui.theme

import androidx.compose.runtime.Stable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Width of the canvas every Crackflix screen is drawn on, in design pixels. */
const val DesignWidth = 1920

/** Height of the canvas every Crackflix screen is drawn on, in design pixels. */
const val DesignHeight = 1080

/** The density at which one design pixel is one physical pixel on a 1080p television. */
const val DesignDensity = 2f

/**
 * A length in design pixels. The designs are authored at 1920 × 1080, so values can be copied from them as they are.
 * [CrackflixTheme] scales the density so 1920 design pixels always span the full width of the screen.
 */
@Stable
inline val Int.px: Dp get() = (this / DesignDensity).dp

@Stable
inline val Float.px: Dp get() = (this / DesignDensity).dp

@Stable
inline val Double.px: Dp get() = (this / DesignDensity).dp

/** A text size in design pixels. */
@Stable
inline val Int.textPx: TextUnit get() = (this / DesignDensity).sp

@Stable
inline val Float.textPx: TextUnit get() = (this / DesignDensity).sp

@Stable
inline val Double.textPx: TextUnit get() = (this / DesignDensity).sp
