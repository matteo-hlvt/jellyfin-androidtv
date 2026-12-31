package app.crackflix.tv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import app.crackflix.tv.ui.component.EllipseGradient
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.control
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.icon.MoonLogo
import app.crackflix.tv.ui.icon.Wordmark
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.blurRadius
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * The root of the sign-in screens: the picture with its fades, the logo and the footer. These screens come before the rail and the
 * clock and have neither.
 *
 * @param dimsCentre darkens the middle of the picture further, for text that has no panel behind it.
 * @param onKey sees every key the focused control leaves unhandled, such as MENU.
 */
@Composable
internal fun LoginPage(
	frame: LoginFrame,
	focus: ScreenFocus,
	modifier: Modifier = Modifier,
	dimsCentre: Boolean = false,
	onKey: (KeyEvent) -> Boolean = { false },
	content: @Composable BoxScope.() -> Unit,
) {
	FocusScreen(focus, modifier.background(CrackflixTheme.colors.ground), onKey = onKey) {
		Splash(frame.splash, dimsCentre)
		Row(
			Modifier.padding(start = 120.px, top = 64.px),
			horizontalArrangement = Arrangement.spacedBy(40.px),
		) {
			MoonLogo(70.px, Modifier.padding(top = 2.px))
			Column {
				// The letters are set a little above the centre of the crescent.
				Wordmark(68.px, Modifier.offset(y = (-5).px))
				if (frame.byline != null) {
					Text(
						frame.byline.uppercase(),
						mono(400, 13, 1, .26),
						Modifier.padding(start = 3.px, top = 5.px),
						color = CrackflixTheme.colors.ink(.62f),
					)
				}
			}
		}
		Facts(
			frame.footer.map(String::uppercase),
			mono(400, 14, 1, .14).copy(shadow = textShadow(y = 2, blur = 12)),
			Modifier.align(Alignment.BottomStart).padding(start = 120.px, bottom = 64.px),
			color = CrackflixTheme.colors.ink(.5f),
		)
		content()
	}
}

@Composable
private fun Splash(splash: Art?, dimsCentre: Boolean) {
	val colors = CrackflixTheme.colors
	val glow = remember(colors) {
		val strength = if (colors.isLight) .16f else .3f
		listOf(
			EllipseGradient(
				centre = Offset(.12f, .04f),
				reach = Size(.62f, .9f),
				stops = listOf(0f to CrackflixPalette.Cyan.copy(alpha = strength), 1f to CrackflixPalette.Cyan.copy(alpha = 0f)),
			),
			EllipseGradient(
				centre = Offset(.86f, .3f),
				reach = Size(.6f, .85f),
				stops = listOf(0f to CrackflixPalette.Violet.copy(alpha = strength), 1f to CrackflixPalette.Violet.copy(alpha = 0f)),
			),
			EllipseGradient(
				centre = Offset(.5f, 1f),
				reach = Size(.7f, .6f),
				stops = listOf(0f to CrackflixPalette.Pink.copy(alpha = strength * .6f), 1f to CrackflixPalette.Pink.copy(alpha = 0f)),
			),
		)
	}
	Box(glow.fold(Modifier.fillMaxSize()) { modifier, light -> modifier.background(light) })
	LogoArtwork(splash, Modifier.fillMaxSize(), Alignment.Center, contentScale = ContentScale.Crop) {}
	Box(
		Modifier
			.fillMaxSize()
			.background(Brush.verticalGradient(0f to colors.ground(.44f), .46f to colors.ground(.4f), 1f to colors.ground(.8f)))
			.background(
				remember(colors, dimsCentre) {
					EllipseGradient(
						centre = Offset(.5f, .48f),
						reach = Size(.58f, .54f),
						stops = if (dimsCentre) {
							listOf(0f to colors.ground(.74f), .5f to colors.ground(.7f), 1f to colors.ground(.92f))
						} else {
							listOf(0f to colors.ground(.34f), .62f to colors.ground(.42f), 1f to colors.ground(.92f))
						},
					)
				},
			),
	)
}

/** Lifts text off the picture behind it. */
@Composable
internal fun textShadow(y: Int, blur: Int): Shadow = with(LocalDensity.current) {
	Shadow(
		// On the light theme the picture is faded to white, so the text gets a light halo instead of a dark one.
		CrackflixTheme.colors.run { if (isLight) ground(.8f) else shadow.copy(alpha = .7f) },
		Offset(0f, y.px.toPx()),
		blurRadius(blur).px.toPx(),
	)
}

/** The dark blue glass of the cards on the sign-in screens. */
@Composable
internal fun Modifier.loginCard(radius: Int, hairline: Float = .26f): Modifier {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(radius.px)
	return this
		.dropShadow(shape, cssShadow(y = 40, blur = 110, color = colors.shadow.copy(alpha = if (colors.isLight) .24f else .62f)))
		.dropShadow(shape, cssShadow(blur = 80, color = CrackflixPalette.Cyan.copy(alpha = .09f)))
		.background(
			remember(colors) {
				if (colors.isLight) cssLinearGradient(150f, 0f to Color.White.copy(alpha = .92f), 1f to colors.ground(.95f))
				else cssLinearGradient(150f, 0f to CardBlue.copy(alpha = .88f), 1f to colors.ground(.92f))
			},
			shape,
		)
		.border(1.px, CrackflixPalette.Cyan.copy(alpha = if (colors.isLight) hairline * 2 else hairline), shape)
}

/** The lit corner of a card. */
private val CardBlue = Color(0xFF0E1628)

/** A button straight on the picture. */
@Composable
internal fun GlassButton(text: String, icon: CrackflixIcon, group: FocusGroup, key: String, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val shape = RoundedCornerShape(15.px)
	Row(
		Modifier
			.height(58.px)
			.control(group, key, enabled = true, onPress)
			.focusRing(rememberFocusTransition(focused), shape, 15.px)
			.background(colors.ground(if (focused) .82f else .6f), shape)
			.background(colors.lift(if (focused) .12f else 0f), shape)
			.border(1.px, colors.lift(.14f), shape)
			.padding(horizontal = 27.px),
		horizontalArrangement = Arrangement.spacedBy(12.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		val tint = colors.ink(if (focused) 1f else .82f)
		Icon(icon, 19.px, tint = tint)
		Text(text, rubik(500, 17), color = tint)
	}
}

/** The label at the top of a sign-in card. */
@Composable
internal fun CardChip(text: String, icon: CrackflixIcon, modifier: Modifier = Modifier) {
	TintedChip(
		text.uppercase(),
		ChipTone.Cyan,
		modifier,
		height = 29,
		padding = 12,
		style = mono(500, 11, 1, .14),
		icon = icon,
	)
}
