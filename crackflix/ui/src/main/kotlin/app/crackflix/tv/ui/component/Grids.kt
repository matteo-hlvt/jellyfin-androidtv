package app.crackflix.tv.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.LocalScreenFocus
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.DesignHeight
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px

/**
 * Folds a page header away while a long grid is scrolled down. The grid decides when; the page and everything pinned to its
 * header follow [fraction].
 */
@Stable
class HeaderState internal constructor(collapsed: Boolean) {
	/** Whether the header is folded away or about to be. */
	var isCollapsed: Boolean by mutableStateOf(collapsed)
		internal set

	/** Set when BACK brought the header back without moving focus. The next move decides again. */
	internal var isHeldOpen: Boolean by mutableStateOf(false)

	/** 0 while the header is fully shown, 1 while it is folded away. */
	var fraction: () -> Float = { if (isCollapsed) 1f else 0f }
		internal set

	/** Shows the header again and keeps focus where it is. */
	internal var expand: () -> Unit = {}
}

@Composable
fun rememberHeaderState(): HeaderState {
	val state = rememberSaveable(saver = Saver({ it.isCollapsed }, { HeaderState(it) })) { HeaderState(false) }
	val fraction = animateFloatAsState(
		targetValue = if (state.isCollapsed) 1f else 0f,
		animationSpec = tween(CrackflixMotion.HeaderCollapse, easing = CrackflixMotion.Arrive),
		label = "header",
	)
	SideEffect { state.fraction = { fraction.value } }
	return state
}

/** Where a grid sits on the page and how it scrolls. All values are design pixels. */
@Immutable
data class GridPlacement(
	val columns: Int,
	val cellWidth: Int,
	val cellHeight: Int,
	val columnGap: Int = 22,
	val rowGap: Int = 26,
	/** Left edge of the first column. */
	val start: Int = 144,
	/** Top of the first row. */
	val top: Int = 300,
	/** Where the top of the focused row holds still while the header is shown. */
	val keyline: Int = top,
	/** Where it holds still while the header is folded away. */
	val collapsedKeyline: Int = 406,
	/** Rows disappear above this line while the header is shown. */
	val clipTop: Int = top - 18,
) {
	val rowPitch: Int get() = cellHeight + rowGap
	val width: Int get() = columns * cellWidth + (columns - 1) * columnGap

	/** Whether [count] cells need more room than the page has, so the grid scrolls at all. */
	fun overflows(count: Int): Boolean = top + rowsOf(count) * rowPitch - rowGap > SafeBottom

	internal fun rowsOf(count: Int): Int = (count + columns - 1) / columns

	companion object {
		/** Posters in rows of [columns], always as wide as the page. */
		fun posters(columns: Int = 8): GridPlacement {
			val metrics = Cards.posters(columns)
			return GridPlacement(columns, metrics.width, metrics.height)
		}

		val Episodes = GridPlacement(4, Cards.Episode.width, Cards.Episode.height, columnGap = 26, rowGap = 30)
		val People = GridPlacement(8, Cards.Person.width, Cards.Person.height, rowGap = 30)
		val Genres = GridPlacement(5, TileStyle.Genre.width, TileStyle.Genre.height, rowGap = 24, top = 210, keyline = 300, clipTop = 190)
		val Studios = GridPlacement(5, TileStyle.Studio.width, TileStyle.Studio.height, rowGap = 26, top = 202, keyline = 300, clipTop = 190)
	}
}

/** Hides the labels of the row above the one that shows behind the pinned pill. */
private const val CollapsedClipTop = 22

/** Rows that stay below the header before it folds away. */
private const val RowsBelowHeader = 2

/**
 * A grid that scrolls so the focused row holds still, and folds the page header away once focus passes the second row.
 *
 * @param keyOf stable key of a cell, or null while it has not loaded. Such cells show a placeholder and cannot take focus.
 * @param header folds away with this grid; null for grids below a fixed header.
 * @param onShow called with the cells on screen, so more can be loaded around them. Also when somebody wants to go to one that has not
 * loaded, because whoever loads them may have given up.
 */
@Composable
fun FocusGrid(
	count: Int,
	keyOf: (Int) -> String?,
	group: FocusGroup,
	placement: GridPlacement,
	modifier: Modifier = Modifier,
	state: LazyGridState = rememberLazyGridState(),
	header: HeaderState? = null,
	onExit: (Move) -> Boolean = { false },
	onShow: (IntRange) -> Unit = {},
	cell: @Composable (index: Int) -> Unit,
) {
	val density = LocalDensity.current
	val columns = placement.columns
	val pitch = with(density) { placement.rowPitch.px.toPx() }
	val scroller = rememberPivotScroller(state, columns, pitch)
	val focus = LocalScreenFocus.current

	fun reveal(index: Int, collapsed: Boolean) {
		val keyline = if (collapsed) placement.collapsedKeyline else placement.keyline
		val offset = (index / columns * placement.rowPitch + placement.top - keyline).coerceAtLeast(0)
		with(density) { scroller.scrollTo(offset.px.toPx(), DesignHeight.px.toPx()) }
	}

	val overflows = placement.overflows(count)
	fun collapsesAt(index: Int) = header != null && overflows && index / columns >= RowsBelowHeader

	val currentOnShow by rememberUpdatedState(onShow)
	SideEffect {
		group.onReveal = { index ->
			if (keyOf(index) == null) currentOnShow(state.shownCells)
			header?.isHeldOpen = false
			val collapsed = collapsesAt(index)
			header?.isCollapsed = collapsed
			reveal(index, collapsed)
		}
		header?.expand = {
			// Taking back a jump also means not to go there once it has loaded.
			focus?.awaited = null
			header.isHeldOpen = true
			header.isCollapsed = false
			reveal(group.currentIndex.coerceAtLeast(0), collapsed = false)
		}
	}
	// A shorter list after a refresh or filter no longer needs the extra room.
	LaunchedEffect(header, overflows) { if (!overflows) header?.isCollapsed = false }
	BackHandler(enabled = header?.isCollapsed == true && focus?.isOwner == true) { header?.expand?.invoke() }
	// The grid stays with the first item it shows, so it has to follow one that a refresh puts somewhere else.
	val follow by rememberUpdatedState { index: Int -> reveal(index, collapsed = header?.isCollapsed == true) }
	LaunchedEffect(group) { snapshotFlow { group.currentIndex }.collect { if (it >= 0) follow(it) } }

	LaunchedEffect(state) { snapshotFlow { state.shownCells }.collect { currentOnShow(it) } }

	val fraction = header?.fraction ?: { 0f }
	LazyVerticalGrid(
		columns = GridCells.Fixed(columns),
		state = state,
		modifier = modifier
			.fillMaxHeight()
			.drawWithContent {
				// Wider than the grid, so the glow of the outer columns is not cut off.
				val reach = 60.px.toPx()
				clipRect(-reach, lerp(placement.clipTop, CollapsedClipTop, fraction()).px.toPx(), size.width + reach, size.height) {
					this@drawWithContent.drawContent()
				}
			}
			.padding(start = placement.start.px)
			.width(placement.width.px)
			.focusGroup(group, FocusLayout.Grid(columns, awaitsCells = true), onExit),
		contentPadding = PaddingValues(top = placement.top.px, bottom = (DesignHeight - SafeBottom).px),
		horizontalArrangement = Arrangement.spacedBy(placement.columnGap.px),
		verticalArrangement = Arrangement.spacedBy(placement.rowGap.px),
		userScrollEnabled = false,
	) {
		items(count, key = { keyOf(it) ?: it }) { index -> Box(Modifier.height(placement.cellHeight.px)) { cell(index) } }
	}
}

private val LazyGridState.shownCells: IntRange
	get() = layoutInfo.visibleItemsInfo.let { (it.firstOrNull()?.index ?: 0)..(it.lastOrNull()?.index ?: 0) }

/** Remembers the focus group of a grid whose cells may still be loading. */
@Composable
fun rememberGridGroup(items: List<MediaCard?>, id: String = "content"): FocusGroup =
	rememberFocusGroup(id, remember(items) { items.map { it?.id } })

/** A grid of media cards. Null items have not loaded yet. */
@Composable
fun MediaGrid(
	items: List<MediaCard?>,
	group: FocusGroup,
	placement: GridPlacement,
	metrics: CardMetrics,
	modifier: Modifier = Modifier,
	state: LazyGridState = rememberLazyGridState(),
	header: HeaderState? = null,
	onExit: (Move) -> Boolean = { false },
	onShow: (IntRange) -> Unit = {},
	onLongPress: ((MediaCard) -> Unit)? = null,
	onPress: (MediaCard) -> Unit,
) {
	FocusGrid(items.size, { items.getOrNull(it)?.id }, group, placement, modifier, state, header, onExit, onShow) { index ->
		val card = items.getOrNull(index)
		if (card == null) PlaceholderCard(metrics)
		else MediaCardItem(card, metrics, group, onLongPress = onLongPress?.let { { it(card) } }) { onPress(card) }
	}
}

/** One entry of a [LetterIndex]. Letters without items stay visible but cannot be focused. */
@Immutable
data class IndexLetter(val label: String, val hasItems: Boolean = true)

/** Quick jump along the right edge of a grid that is sorted by name. */
@Composable
fun BoxScope.LetterIndex(
	letters: List<IndexLetter>,
	current: String?,
	group: FocusGroup,
	modifier: Modifier = Modifier,
	header: HeaderState? = null,
	onExit: (Move) -> Boolean = { false },
	onSelect: (String) -> Unit,
) {
	val fraction = header?.fraction ?: { 0f }

	// The strip is taller than the space below an expanded header, so it follows focus.
	val focusedIndex = letters.indexOfFirst { it.label == group.focusedKey }
	val top = if (header?.isCollapsed == true) CollapsedLettersTop else LettersTop
	val overflow = (top + letters.size * LetterPitch - SafeBottom).coerceAtLeast(0)
	val shift by animateFloatAsState(
		targetValue = if (focusedIndex < 0) 0f
		else (top + focusedIndex * LetterPitch + LetterPitch / 2 - DesignHeight / 2).coerceIn(0, overflow).toFloat(),
		animationSpec = tween(CrackflixMotion.Scroll, easing = CrackflixMotion.Arrive),
		label = "letters",
	)
	Box(
		modifier
			.align(Alignment.TopEnd)
			.width(68.px)
			.fillMaxHeight()
			.drawWithContent {
				val y = lerp((LettersTop - 8).px.toPx(), (CollapsedLettersTop - 8).px.toPx(), fraction())
				clipRect(top = y) { this@drawWithContent.drawContent() }
			}
			.clipToBounds(),
	) {
		Column(
			Modifier
				.align(Alignment.TopEnd)
				.padding(end = 8.px)
				.offset { IntOffset(0, (lerp(LettersTop.toFloat(), CollapsedLettersTop.toFloat(), fraction()) - shift).px.roundToPx()) }
				.width(44.px)
				.focusGroup(group, FocusLayout.Column, onExit),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(2.px),
		) {
			letters.forEach { letter -> LetterCell(letter, letter.label == current, group) { onSelect(letter.label) } }
		}
	}
}

@Composable
private fun LetterCell(letter: IndexLetter, isCurrent: Boolean, group: FocusGroup, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(letter.label)
	val shape = RoundedCornerShape(8.px)
	val description = stringResource(R.string.crackflix_nav_letter, letter.label)
	Box(
		Modifier
			.size(32.px, 27.px)
			.then(
				if (letter.hasItems) {
					Modifier
						.focusItem(group, letter.label)
						.pressable(onPress = onPress)
						.semantics { contentDescription = description }
				} else Modifier,
			)
			.focusRing(rememberFocusTransition(focused), shape, 8.px)
			.background(if (isCurrent) colors.solid else colors.ink(0f), shape),
		contentAlignment = Alignment.Center,
	) {
		Text(
			letter.label,
			mono(500, 14),
			color = when {
				isCurrent -> colors.onSolid
				!letter.hasItems -> colors.ink(.22f)
				else -> colors.ink(if (focused) 1f else .44f)
			},
		)
	}
}

/** Remembers the focus group of a [LetterIndex]. Focus enters on the letter of the item it came from. */
@Composable
fun rememberLetterGroup(letters: List<IndexLetter>, current: String?): FocusGroup =
	rememberFocusGroup("letters", letters.map { it.label.takeIf { _ -> it.hasItems } }, homeKey = current)

private const val LetterPitch = 29
private const val LettersTop = 300
private const val CollapsedLettersTop = 140
