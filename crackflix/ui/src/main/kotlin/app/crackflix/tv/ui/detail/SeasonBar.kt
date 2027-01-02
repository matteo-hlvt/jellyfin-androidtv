package app.crackflix.tv.ui.detail

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.model.Season
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlinx.coroutines.flow.first
import kotlin.math.roundToInt

/** Room for the focus ring around the tabs, which would be cut off at the edge of the scrolling area otherwise. */
private const val RingRoom = 4

/** Heading, season tabs and what the selected season holds. */
@Composable
internal fun SeasonBar(
	seasons: List<Season>,
	selected: Season,
	group: FocusGroup,
	onSelect: (String) -> Unit,
	modifier: Modifier = Modifier,
	onExit: (Move) -> Boolean,
) {
	Row(
		modifier.padding(start = 164.px, end = 96.px).height(42.px).wrapContentHeight(unbounded = true),
		horizontalArrangement = Arrangement.spacedBy((26 - RingRoom).px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(stringResource(R.string.crackflix_detail_episodes), CrackflixType.RowTitle, Modifier.semantics { heading() })
		SeasonTabs(seasons, selected.id, group, onSelect, Modifier.weight(1f, fill = false), onExit)
		val summary = listOfNotNull(
			selected.episodeCount?.takeIf { it > 0 }?.let { pluralStringResource(R.plurals.crackflix_detail_episode_count, it, it) },
			selected.unwatchedCount?.takeIf { it > 0 }?.let { stringResource(R.string.crackflix_detail_unwatched_count, it) },
		)
		if (summary.isNotEmpty()) {
			Text(summary.joinToString(" · ").uppercase(), mono(400, 14, 1, .1), color = CrackflixTheme.colors.ink(.35f))
		}
	}
}

/** The tabs scroll when there are more than fit, and keep the focused one in the middle. */
@Composable
private fun SeasonTabs(
	seasons: List<Season>,
	selected: String,
	group: FocusGroup,
	onSelect: (String) -> Unit,
	modifier: Modifier,
	onExit: (Move) -> Boolean,
) {
	val state = rememberScrollState()
	val scroller = rememberPivotScroller(state)
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	val centers = remember { mutableMapOf<String, Float>() }
	fun targetOf(id: String?): Float? = centers[id]?.let { center ->
		// Placement counts from the left, scrolling from the start of the row.
		val fromStart = if (isRtl) state.maxValue + state.viewportSize - center else center
		(fromStart - state.viewportSize / 2f).coerceIn(0f, state.maxValue.toFloat())
	}
	SideEffect {
		group.onReveal = { index -> targetOf(seasons.getOrNull(index)?.id)?.let { scroller.scrollTo(it, state.viewportSize.toFloat()) } }
	}
	LaunchedEffect(state) {
		snapshotFlow { state.viewportSize }.first { it > 0 }
		if (!group.hasFocus) targetOf(selected)?.let { state.scrollTo(it.roundToInt()) }
	}
	Row(
		modifier
			.fadingEdges(state)
			.horizontalScroll(state, enabled = false)
			.padding(RingRoom.px)
			.focusGroup(group, FocusLayout.Row, onExit),
		horizontalArrangement = Arrangement.spacedBy(6.px),
	) {
		seasons.forEach { season ->
			SeasonTab(season, season.id == selected, group, Modifier.onPlaced { centers[season.id] = it.boundsInParent().center.x }) {
				if (season.id != selected) onSelect(season.id)
			}
		}
	}
}

@Composable
private fun SeasonTab(season: Season, isSelected: Boolean, group: FocusGroup, modifier: Modifier, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(season.id)
	val shape = RoundedCornerShape(11.px)
	Box(
		modifier
			.height(42.px)
			.focusItem(group, season.id)
			.pressable(role = Role.Tab, onPress = onPress)
			.semantics { selected = isSelected }
			.focusRing(rememberFocusTransition(focused), shape, 11.px)
			.then(if (isSelected) Modifier.background(colors.ink(.13f), shape).border(1.px, colors.lift(.12f), shape) else Modifier)
			.padding(horizontal = if (isSelected) 18.px else 17.px),
		contentAlignment = Alignment.Center,
	) {
		Text(season.label, rubik(if (isSelected) 500 else 400, 16), color = colors.ink(if (isSelected || focused) 1f else .48f))
	}
}

/** Fades out the edges behind which there are more tabs. */
private fun Modifier.fadingEdges(state: ScrollState): Modifier = this
	.graphicsLayer { compositingStrategy = if (state.maxValue > 0) CompositingStrategy.Offscreen else CompositingStrategy.Auto }
	.drawWithContent {
		drawContent()
		if (state.maxValue == 0) return@drawWithContent
		val width = 72.px.toPx() / size.width
		val isRtl = layoutDirection == LayoutDirection.Rtl
		val start = if (state.value > 0) Color.Transparent else Color.Black
		val end = if (state.value < state.maxValue) Color.Transparent else Color.Black
		drawRect(
			Brush.horizontalGradient(
				0f to if (isRtl) end else start,
				width to Color.Black,
				1f - width to Color.Black,
				1f to if (isRtl) start else end,
			),
			blendMode = BlendMode.DstIn,
		)
	}
