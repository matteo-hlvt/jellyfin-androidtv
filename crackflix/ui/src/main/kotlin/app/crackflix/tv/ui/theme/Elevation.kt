package app.crackflix.tv.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.shadow.Shadow
import androidx.compose.ui.unit.DpOffset

/** Skia derives a blur's sigma from its radius with these two constants, CSS uses half the blur length. */
private const val SkiaBlurScale = .57735f
private const val SkiaBlurBias = .5f

/** The mask-filter radius, in design pixels, that looks like a CSS blur of [cssBlur] design pixels. */
fun blurRadius(cssBlur: Number): Float = ((cssBlur.toFloat() / 2f - SkiaBlurBias) / SkiaBlurScale).coerceAtLeast(0f)

/** A box shadow written like CSS: offsets, blur and spread in design pixels. */
fun cssShadow(x: Number = 0, y: Number = 0, blur: Number = 0, color: Color, spread: Number = 0): Shadow = Shadow(
	radius = blurRadius(blur).px,
	color = color,
	spread = spread.toFloat().px,
	offset = DpOffset(x.toFloat().px, y.toFloat().px),
)
