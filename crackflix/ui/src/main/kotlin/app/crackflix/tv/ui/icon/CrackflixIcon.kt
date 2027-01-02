package app.crackflix.tv.ui.icon

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.theme.CrackflixTheme

/** Side of the grid icon paths are drawn on. */
private const val IconGrid = 24f

/** An outline icon. Its paths are parsed once, on first use. */
@Stable
class CrackflixIcon internal constructor(
	val name: String,
	private vararg val data: String,
	/** Mirrors the icon in right-to-left layouts. */
	val autoMirror: Boolean = false,
) {
	internal val paths: List<Path> by lazy(LazyThreadSafetyMode.NONE) {
		data.map { PathParser().parsePathString(it).toPath() }
	}

	override fun toString() = "CrackflixIcon($name)"
}

/**
 * Draws [icon] at [size]. Leave [contentDescription] null when a label beside the icon already names it.
 *
 * @param strokeWidth line width on the 24-unit grid; the design uses 2 by default, 1.9 in the rail, 2.4 for play and 3 for badges.
 * @param filled fills the shape as well, which the design does for play, pause and an active heart.
 */
@Composable
fun Icon(
	icon: CrackflixIcon,
	size: Dp,
	modifier: Modifier = Modifier,
	tint: Color = CrackflixTheme.colors.ink(),
	strokeWidth: Float = 2f,
	filled: Boolean = false,
	contentDescription: String? = null,
) {
	val mirror = icon.autoMirror && LocalLayoutDirection.current == LayoutDirection.Rtl
	val semantics = if (contentDescription == null) Modifier else Modifier.semantics {
		this.contentDescription = contentDescription
		role = Role.Image
	}

	Canvas(modifier.size(size).then(semantics)) {
		val scale = this.size.minDimension / IconGrid
		val stroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
		withTransform({
			if (mirror) scale(-1f, 1f)
			scale(scale, scale, pivot = Offset.Zero)
		}) {
			icon.paths.forEach { path ->
				if (filled) drawPath(path, tint)
				drawPath(path, tint, style = stroke)
			}
		}
	}
}
