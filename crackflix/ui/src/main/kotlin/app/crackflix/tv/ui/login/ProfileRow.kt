package app.crackflix.tv.ui.login

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidthIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.DesignWidth
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * The profiles side by side, in the middle of the page. When there are more than fit, the row scrolls with focus.
 *
 * @param profiles null while they load, which shows empty tiles.
 */
@Composable
internal fun ProfileRow(
	profiles: List<SavedProfile>?,
	openingId: String?,
	group: FocusGroup,
	onExit: (Move) -> Boolean,
	onOptions: (SavedProfile) -> Unit,
	onSelect: (SavedProfile) -> Unit,
) {
	val density = LocalDensity.current
	val state = rememberLazyListState()
	val scroller = rememberPivotScroller(state) { index -> with(density) { (index * Pitch).px.toPx() } }
	val centre = (DesignWidth - TileSize) / 2 - RowPadding
	SideEffect {
		group.onReveal = { index ->
			with(density) { scroller.scrollTo((index * Pitch - centre).coerceAtLeast(0).px.toPx(), DesignWidth.px.toPx()) }
		}
	}
	val loading = stringResource(R.string.crackflix_login_profiles_loading)
	LazyRow(
		state = state,
		modifier = Modifier
			.padding(top = 494.px)
			.fillMaxWidth()
			.focusGroup(group, FocusLayout.Row, onExit)
			.then(if (profiles == null) Modifier.semantics { contentDescription = loading } else Modifier),
		contentPadding = PaddingValues(horizontal = RowPadding.px),
		horizontalArrangement = Arrangement.spacedBy((Pitch - TileSize).px, Alignment.CenterHorizontally),
		userScrollEnabled = false,
	) {
		if (profiles == null) {
			items(PlaceholderCount) { PlaceholderTile() }
		} else {
			items(profiles, key = { it.id }) { profile ->
				ProfileTile(profile, profile.id == openingId, group, { onOptions(profile) }) { onSelect(profile) }
			}
		}
	}
}

@Composable
private fun ProfileTile(profile: SavedProfile, isOpening: Boolean, group: FocusGroup, onOptions: () -> Unit, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(profile.id)
	val shape = RoundedCornerShape(TileRadius.px)
	val remove = stringResource(R.string.crackflix_login_profile_remove)
	Column(
		Modifier
			.width(TileSize.px)
			.focusItem(group, profile.id)
			.pressable(onLongPress = onOptions, onPress = onPress)
			.semantics {
				customActions = listOf(
					CustomAccessibilityAction(remove) {
						onOptions()
						true
					},
				)
			},
		horizontalAlignment = Alignment.CenterHorizontally,
	) {
		Box(
			Modifier
				.size(TileSize.px)
				.dropShadow(shape, cssShadow(y = 14, blur = 40, color = colors.shadow.copy(alpha = .4f)))
				.focusRing(rememberFocusTransition(focused), shape, TileRadius.px, FocusGlow.Card)
				.background(remember(profile.hue) { tileFill(profile.hue) }, shape)
				.border(1.px, OnTile.copy(alpha = .14f), shape),
			contentAlignment = Alignment.Center,
		) {
			// The initial stays behind the picture for as long as that loads.
			Text(profile.initial, rubik(600, 56), Modifier.clearAndSetSemantics {}, color = OnTile.copy(alpha = if (focused) 1f else .82f))
			LogoArtwork(profile.picture, Modifier.fillMaxSize().clip(shape), Alignment.Center, contentScale = ContentScale.Crop) {}
		}
		val shadow = textShadow(y = 2, blur = 12)
		// Names may be wider than the tile, up to the middle of the gap beside it.
		val label = Modifier.requiredWidthIn(max = (Pitch - 16).px)
		Text(
			profile.name,
			rubik(500, 21).copy(shadow = shadow),
			Modifier.padding(top = 18.px).then(label),
			color = colors.ink(if (focused) 1f else .84f),
			align = TextAlign.Center,
		)
		val caption = if (isOpening) stringResource(R.string.crackflix_login_password_checking) else profile.caption
		if (caption != null) {
			Text(
				caption.uppercase(),
				mono(400, 13, 1, .06).copy(shadow = shadow),
				Modifier.padding(top = 9.px).then(label),
				color = colors.ink(.62f),
				align = TextAlign.Center,
			)
		}
	}
}

@Composable
private fun PlaceholderTile() {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(TileRadius.px)
	Column(Modifier.width(TileSize.px), horizontalAlignment = Alignment.CenterHorizontally) {
		Box(
			Modifier
				.size(TileSize.px)
				.background(colors.lift(.06f), shape)
				.background(rememberStripes(), shape)
				.border(1.px, colors.lift(.08f), shape),
		)
		Box(Modifier.padding(top = 21.px).size(84.px, 14.px).background(colors.lift(.1f), RoundedCornerShape(7.px)))
	}
}

private fun tileFill(hue: Int) = cssLinearGradient(
	150f,
	0f to Color.hsl(hue.toFloat(), .38f, .32f),
	1f to Color.hsl(hue.toFloat(), .38f, .16f),
)

/** Text on a tile, which is dark in both themes. */
private val OnTile = Color(0xFFF4F6FB)

private const val TileSize = 152
private const val TileRadius = 26

/** Distance from one profile to the next. */
private const val Pitch = TileSize + 45

/** Space on both sides of a row that is wider than the screen. */
private const val RowPadding = 120
private const val PlaceholderCount = 3
