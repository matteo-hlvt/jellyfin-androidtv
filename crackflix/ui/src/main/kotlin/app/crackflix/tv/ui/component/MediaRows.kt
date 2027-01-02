package app.crackflix.tv.ui.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.DesignWidth
import app.crackflix.tv.ui.theme.px

/** Where a row sits on the page and where focus holds still in it. All values are design pixels from the left of the screen. */
@Immutable
data class RowPlacement(
	/** Left edge of the title and the first card. */
	val start: Int,
	/** Where the focused card holds still while the row scrolls. Null means the place of the third card. */
	val pivot: Int? = null,
	/** Where the last card ends once the row is fully scrolled. */
	val end: Int = 1824,
	/** Cards disappear to the left of this line. */
	val clip: Int = RailWidth,
) {
	companion object {
		val Browse = RowPlacement(start = 144)
		val Home = RowPlacement(start = 164)
		val Detail = RowPlacement(start = 164, pivot = 677)
	}
}

/** Space between a row's title and its cards. */
internal const val RowTitleHeight = 28
internal const val RowTitleGap = 20

/** Space between the cards of a row. */
val RowStyle.gap: Int
	get() = when (this) {
		RowStyle.Poster, RowStyle.Landscape -> 22
		RowStyle.Episode -> 26
		RowStyle.Cast -> 30
	}

/** Height of a whole row, from the top of its title to the bottom of its labels. */
val CardMetrics.rowHeight: Int get() = RowTitleHeight + RowTitleGap + height

/** How many cards stand in for a row that is still loading. */
private val RowStyle.placeholders: Int
	get() = when (this) {
		RowStyle.Poster, RowStyle.Cast -> 8
		RowStyle.Landscape, RowStyle.Episode -> 5
	}

/** Title of a row or section, with an optional detail such as a count. */
@Composable
fun RowTitle(title: String, detail: String?, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	Row(modifier.height(RowTitleHeight.px), Arrangement.spacedBy(16.px)) {
		Text(title, CrackflixType.RowTitle, Modifier.weight(1f, fill = false).alignByBaseline().semantics { heading() })
		if (detail != null) Text(detail.uppercase(), CrackflixType.RowCount, Modifier.alignByBaseline(), color = colors.ink(.34f))
	}
}

/** Remembers the focus group of a row that is nested in a [PivotColumn]. */
@Composable
fun rememberRowGroup(row: MediaRow): FocusGroup =
	rememberFocusGroup("row-${row.id}", remember(row.cards) { row.cards.map { it.id } }, owner = null)

/** A titled row of cards that scrolls so the focused card holds still. */
@Composable
fun MediaRowView(
	row: MediaRow,
	group: FocusGroup,
	placement: RowPlacement,
	modifier: Modifier = Modifier,
	metrics: CardMetrics = Cards.of(row.style),
	gap: Int = row.style.gap,
	titleGap: Int = RowTitleGap,
	state: LazyListState = rememberLazyListState(),
	onEndReached: () -> Unit = {},
	onLongPress: ((MediaCard) -> Unit)? = null,
	onPress: (MediaCard) -> Unit,
) {
	Column(modifier.fillMaxWidth(), Arrangement.spacedBy(titleGap.px)) {
		RowTitle(row.title, row.detail, Modifier.padding(start = placement.start.px, end = 96.px))
		CardStrip(
			count = row.cards.size,
			placeholders = if (row.isLoading && row.cards.isEmpty()) row.style.placeholders else 0,
			keyOf = { row.cards[it].id },
			group = group,
			placement = placement,
			width = metrics.width,
			height = metrics.height,
			gap = gap,
			state = state,
			onEndReached = onEndReached,
			placeholder = { PlaceholderCard(metrics) },
		) { index, origin ->
			val card = row.cards[index]
			MediaCardItem(card, metrics, group, origin = origin, onLongPress = onLongPress?.let { { it(card) } }) { onPress(card) }
		}
	}
}

/**
 * A horizontally scrolling strip of equally wide cards. Use [MediaRowView] for media; this is for strips with their own card
 * design, such as the episodes of a season.
 */
@Composable
fun CardStrip(
	count: Int,
	keyOf: (Int) -> String,
	group: FocusGroup,
	placement: RowPlacement,
	width: Int,
	height: Int,
	gap: Int,
	modifier: Modifier = Modifier,
	placeholders: Int = 0,
	state: LazyListState = rememberLazyListState(),
	onEndReached: () -> Unit = {},
	onExit: (Move) -> Boolean = { false },
	placeholder: @Composable () -> Unit = {},
	card: @Composable (index: Int, origin: TransformOrigin) -> Unit,
) {
	val density = LocalDensity.current
	val pitch = width + gap
	val still = (placement.pivot ?: (placement.start + pitch * 2)) - placement.start
	val scroller = rememberPivotScroller(state) { index -> with(density) { (index * pitch).px.toPx() } }
	SideEffect {
		group.onReveal = { index ->
			with(density) { scroller.scrollTo((index * pitch - still).coerceAtLeast(0).px.toPx(), DesignWidth.px.toPx()) }
		}
	}
	// The strip stays with the first card it shows, so it has to follow when a refresh adds one before it or moves the focused one.
	LaunchedEffect(group.keys) { group.onReveal(group.entryIndex.coerceAtLeast(0)) }

	val currentOnEndReached by rememberUpdatedState(onEndReached)
	val currentCount by rememberUpdatedState(count)
	LaunchedEffect(group) {
		// Every step near the end asks again, because loading more may have failed the last time.
		val nearEnd = derivedStateOf { group.currentIndex.takeIf { group.focusedKey != null && it >= currentCount - PrefetchCards } }
		snapshotFlow { nearEnd.value to currentCount }.collect { (index, _) -> if (index != null) currentOnEndReached() }
	}

	LazyRow(
		state = state,
		modifier = modifier
			.padding(start = placement.clip.px)
			.fillMaxWidth()
			.height(height.px)
			.focusGroup(group, FocusLayout.Row, onExit),
		contentPadding = PaddingValues(start = (placement.start - placement.clip).px, end = (DesignWidth - placement.end).px),
		horizontalArrangement = Arrangement.spacedBy(gap.px),
		userScrollEnabled = false,
	) {
		items(count, key = keyOf) { index ->
			// The first and last card grow inwards, so the content margins stay straight.
			card(index, if (index == 0) StartEdge else if (index == count - 1 && count > 2) EndEdge else TransformOrigin.Center)
		}
		items(placeholders) { placeholder() }
	}
}

/** Start loading more once focus is this close to the last card. */
private const val PrefetchCards = 8

private val StartEdge = TransformOrigin(0f, .5f)
private val EndEdge = TransformOrigin(1f, .5f)

/**
 * The stacked rows of Home, Recommended and Discover. The focused row always takes the place of the first one; the rows above it
 * disappear behind the hero or header.
 *
 * @param top where the title of the focused row sits.
 * @param clipTop rows disappear above this line.
 * @param spacing space below a row of each style.
 */
@Composable
fun RowStack(
	rows: List<MediaRow>,
	group: FocusGroup,
	placement: RowPlacement,
	top: Int,
	clipTop: Int,
	modifier: Modifier = Modifier,
	spacing: (RowStyle) -> Int = { 36 },
	gap: (RowStyle) -> Int = { it.gap },
	onExit: (Move) -> Boolean = { false },
	onFocus: (MediaRow, MediaCard) -> Unit = { _, _ -> },
	onEndReached: (MediaRow) -> Unit = {},
	onLongPress: ((MediaRow, MediaCard) -> Unit)? = null,
	onPress: (MediaRow, MediaCard) -> Unit,
) {
	val sections = rows.map { row ->
		Section(row.id, Cards.of(row.style).rowHeight + spacing(row.style), canFocus = row.cards.isNotEmpty()) {
			val rowGroup = rememberRowGroup(row)
			val focusedKey = rowGroup.focusedKey
			LaunchedEffect(focusedKey, row.cards) {
				row.cards.firstOrNull { it.id == focusedKey }?.let { onFocus(row, it) }
			}
			MediaRowView(
				row = row,
				group = rowGroup,
				placement = placement,
				modifier = Modifier.focusItem(group, row.id, rowGroup),
				gap = gap(row.style),
				onEndReached = { onEndReached(row) },
				onLongPress = onLongPress?.let { { card -> it(row, card) } },
				onPress = { onPress(row, it) },
			)
		}
	}
	PivotColumn(sections, group, VerticalPivot.Top, modifier, top, clipTop, onExit = onExit)
}

/** Remembers the focus group of a [RowStack]. */
@Composable
fun rememberRowStackGroup(rows: List<MediaRow>, id: String = "content"): FocusGroup =
	rememberFocusGroup(id, rows.map { row -> row.id.takeIf { row.cards.isNotEmpty() } })
