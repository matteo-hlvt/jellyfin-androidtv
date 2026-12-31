package app.crackflix.tv.ui.browse

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.component.BrowseScope
import app.crackflix.tv.ui.component.FocusGrid
import app.crackflix.tv.ui.component.GridPlacement
import app.crackflix.tv.ui.component.TileCard
import app.crackflix.tv.ui.component.TileCardItem
import app.crackflix.tv.ui.component.TileStyle
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px

/** A grid of genres, studios or collections below a fixed header. Shows placeholders while [tiles] is null. */
@Composable
internal fun TileGrid(
	tiles: List<TileCard>?,
	style: TileStyle,
	placement: GridPlacement,
	scope: BrowseScope,
	onFocus: (TileCard) -> Unit,
	onShow: (IntRange) -> Unit,
	onOpen: (TileCard) -> Unit,
) {
	val group = rememberFocusGroup("content", remember(tiles) { tiles?.map { it.id } ?: List(LoadingTiles) { null } })
	val focusedKey = group.focusedKey
	LaunchedEffect(focusedKey, tiles) { tiles?.firstOrNull { it.id == focusedKey }?.let(onFocus) }

	FocusGrid(
		count = tiles?.size ?: LoadingTiles,
		keyOf = { tiles?.getOrNull(it)?.id },
		group = group,
		placement = placement,
		onExit = scope::leave,
		onShow = rememberShownCells(tiles) { if (tiles != null) onShow(it) },
	) { index ->
		val tile = tiles?.getOrNull(index)
		if (tile == null) PlaceholderTile(style) else TileCardItem(tile, style, group) { onOpen(tile) }
	}
}

@Composable
private fun PlaceholderTile(style: TileStyle) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(style.radius.px)
	Box(Modifier.size(style.width.px, style.height.px).background(colors.lift(.035f), shape).border(1.px, colors.lift(.05f), shape))
}

private const val LoadingTiles = 15
