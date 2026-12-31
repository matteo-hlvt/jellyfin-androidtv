package app.crackflix.tv.ui.focus

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.zIndex
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.px
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** The glow under a focused element. Controls have none. */
enum class FocusGlow { None, Card, Circle }

/** The animated part of a focus transition: the ring and glow lead, the scale follows. */
@Stable
class FocusTransition internal constructor(focused: Boolean) {
	internal val ring = Animatable(if (focused) 1f else 0f)
	internal val growth = Animatable(if (focused) 1f else 0f)

	/** False once the transition has settled in the unfocused state, so idle items cost nothing to draw. */
	internal var isVisible by mutableStateOf(focused)

	/** Opacity of the ring and glow. */
	val ringAlpha: Float get() = ring.value

	/** Scale of the focused artwork. */
	val scale: Float get() = 1f + (CrackflixMotion.FocusScale - 1f) * growth.value
}

/** Runs the focus transition of one element. */
@Composable
fun rememberFocusTransition(focused: Boolean): FocusTransition {
	val transition = remember { FocusTransition(focused) }
	val pace = LocalFocusHost.current.pace
	val reduceMotion = CrackflixTheme.appearance.reduceMotion

	LaunchedEffect(focused, reduceMotion) {
		if (focused) transition.isVisible = true
		val target = if (focused) 1f else 0f
		coroutineScope {
			launch {
				transition.ring.animateTo(
					target,
					when {
						pace.isHeld -> tween(CrackflixMotion.FocusRepeat)
						focused -> tween(CrackflixMotion.RingEnter, easing = CrackflixMotion.Arrive)
						else -> tween(CrackflixMotion.FocusExit, easing = CrackflixMotion.Leave)
					},
				)
			}
			launch {
				transition.growth.animateTo(
					if (reduceMotion) 0f else target,
					when {
						pace.isHeld || reduceMotion -> snap()
						focused -> tween(CrackflixMotion.FocusEnter, easing = CrackflixMotion.Arrive)
						else -> tween(CrackflixMotion.FocusExit, easing = CrackflixMotion.Leave)
					},
				)
			}
		}
		if (!focused) transition.isVisible = false
	}
	return transition
}

/** Scales artwork, together with its labels, while it is focused, and raises it above its neighbours. */
fun Modifier.focusScale(transition: FocusTransition, origin: TransformOrigin = TransformOrigin.Center): Modifier = this
	.zIndex(if (transition.isVisible) 1f else 0f)
	.graphicsLayer {
		scaleX = transition.scale
		scaleY = transition.scale
		transformOrigin = origin
	}

/**
 * Ring A: a 3 px line around artwork and dark controls, with an optional glow. Place it before clipping and backgrounds.
 *
 * @param radius corner radius of the element; use [CircleRadius] for circles.
 * @param inset draws the ring inside the bounds, for elements that must not grow past their container.
 */
@Composable
fun Modifier.focusRing(
	transition: FocusTransition,
	shape: Shape,
	radius: Dp,
	glow: FocusGlow = FocusGlow.None,
	inset: Boolean = false,
	width: Dp = 3.px,
	color: Color = CrackflixTheme.colors.ring,
): Modifier {
	if (!transition.isVisible) return this
	val shadow = glowShadow(glow)
	return this
		.then(if (shadow == null) Modifier else Modifier.dropShadow(shape) {
			this.radius = shadow.radius.toPx()
			this.color = shadow.color
			this.offset = Offset(shadow.offset.x.toPx(), shadow.offset.y.toPx())
			this.alpha = transition.ringAlpha
		})
		.drawWithContent {
			drawContent()
			val line = width.toPx()
			val grow = if (inset) -line / 2f else line / 2f
			val corner = if (radius == CircleRadius) size.minDimension / 2f + grow else (radius.toPx() + grow).coerceAtLeast(0f)
			drawRoundRect(
				color = color,
				topLeft = Offset(-grow, -grow),
				size = Size(size.width + grow * 2, size.height + grow * 2),
				cornerRadius = CornerRadius(corner),
				style = Stroke(line),
				alpha = transition.ringAlpha,
			)
		}
}

/** Ring B: the accent halo around light-filled controls, where ring A would disappear into the fill. */
@Composable
fun Modifier.focusHalo(transition: FocusTransition, shape: Shape, radius: Dp, width: Dp = 4.px): Modifier =
	focusRing(transition, shape, radius, width = width, color = CrackflixTheme.appearance.accent.glow.copy(alpha = .55f))

/** Marks a shape as a circle for [focusRing]. */
val CircleRadius = Dp.Infinity

@Composable
private fun glowShadow(glow: FocusGlow): Shadow? {
	val accent = CrackflixTheme.appearance.accent.glow
	return remember(glow, accent) {
		when (glow) {
			FocusGlow.None -> null
			FocusGlow.Card -> cssShadow(y = 22, blur = 54, color = accent.copy(alpha = .28f))
			FocusGlow.Circle -> cssShadow(y = 18, blur = 44, color = accent.copy(alpha = .26f))
		}
	}
}

