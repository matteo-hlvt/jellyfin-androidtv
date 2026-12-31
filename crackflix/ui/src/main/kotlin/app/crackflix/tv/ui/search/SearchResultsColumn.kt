package app.crackflix.tv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.CardStrip
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.EdgeFade
import app.crackflix.tv.ui.component.MediaCardItem
import app.crackflix.tv.ui.component.PivotColumn
import app.crackflix.tv.ui.component.PlaceholderCard
import app.crackflix.tv.ui.component.RowPlacement
import app.crackflix.tv.ui.component.SafeBottom
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.gap
import app.crackflix.tv.ui.component.icon
import app.crackflix.tv.ui.component.rememberRowGroup
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Left edge of the results. */
internal const val ResultsStart = 784

/** Cards scrolling out of a row disappear here, just right of the keyboard. */
internal const val ResultsClip = 760

private const val HeadingHeight = 28
private const val HeadingGap = 16
private const val RowSpacing = 20
private const val RowNoticeHeight = 116

/** Where the results sit and scroll, in design pixels from the top of the page. */
@Immutable
internal data class ResultsPlacement(
	/** Top of the first heading. */
	val top: Int,
	/** Results disappear above this line. */
	val clipTop: Int,
	/** Where the heading of the focused row holds still, if there is anything below it to scroll to. */
	val keyline: Int,
	/** Space below the best match. */
	val topSpacing: Int,
)

/** What the results column lists: the best match, then the rows. */
@Immutable
internal data class ResultList(
	/** Results of another query start from the beginning again. */
	val query: String,
	val top: TopResult? = null,
	val rows: List<MediaRow> = emptyList(),
	val notices: Map<String, Notice> = emptyMap(),
) {
	/** Ids of what can take focus, in order. */
	val focusKeys: List<String?>
		get() = listOfNotNull(top).map { result -> TopSection.takeIf { result.focusKeys().any { it != null } } } + rows.map(::keyOf)

	/** Bottom of the last row, relative to the first heading. */
	fun height(placement: ResultsPlacement): Int =
		(if (top != null) topHeight(placement) else 0) + rows.sumOf(::rowHeight) - if (rows.isEmpty()) placement.topSpacing else RowSpacing

	fun topHeight(placement: ResultsPlacement): Int = HeadingHeight + HeadingGap + TopResultHeight + placement.topSpacing

	fun rowHeight(row: MediaRow): Int =
		HeadingHeight + HeadingGap + (if (row.id in notices) RowNoticeHeight else Cards.of(row.style).height) + RowSpacing

	fun keyOf(row: MediaRow): String? {
		val notice = notices[row.id]
		return row.id.takeIf { if (notice != null) notice.action != null else row.cards.isNotEmpty() }
	}
}

private const val TopSection = "top-result"

/**
 * Results below each other. The column scrolls with focus.
 *
 * @param isTyping whether the keyboard has focus. The column shows its start again as soon as it does.
 */
@Composable
internal fun SearchResultsColumn(
	list: ResultList,
	placement: ResultsPlacement,
	actions: SearchActions,
	state: LazyListState,
	isTyping: () -> Boolean,
	onExit: (Move) -> Boolean,
) {
	val group = rememberFocusGroup(ResultsRegion, list.focusKeys)
	val sections = buildList {
		list.top?.let { top ->
			add(
				Section(TopSection, list.topHeight(placement)) {
					val buttons = rememberFocusGroup(TopSection, top.focusKeys(), owner = null)
					OnNewQuery(list.query) { if (!buttons.hasFocus) buttons.reset() }
					Column(Modifier.padding(start = ResultsStart.px, end = 56.px), Arrangement.spacedBy(HeadingGap.px)) {
						ResultHeading(stringResource(R.string.crackflix_search_top_result), top.caption)
						TopResultCard(top, buttons, Modifier.focusItem(group, TopSection, buttons)) { actions.onTopAction(top, it) }
					}
				},
			)
		}
		list.rows.forEach { row ->
			val notice = list.notices[row.id]
			add(
				Section(row.id, list.rowHeight(row)) {
					if (notice != null) {
						RowNotice(row, notice, group) { actions.onRowNotice(row) }
					} else {
						ResultRow(row, list.query, group, { actions.onEndReached(row) }) { actions.onSelect(row, it) }
					}
				},
			)
		}
	}
	// The column stops once the last row is fully in view.
	val end = (placement.top + list.height(placement) - SafeBottom).coerceAtLeast(0)
	PivotColumn(
		sections = sections,
		group = group,
		pivot = { _, start -> (placement.top + start - placement.keyline).coerceIn(0, end) },
		top = placement.top,
		clipTop = placement.clipTop,
		state = state,
		onExit = onExit,
	)
	if (placement.clipTop > 0) {
		EdgeFade(Modifier.padding(start = (ResultsStart - 24).px, top = placement.clipTop.px).height(24.px)) { state.canScrollBackward }
	}

	fun showStart() {
		group.reset()
		group.onReveal(0)
	}
	OnNewQuery(list.query) { if (!group.hasFocus) showStart() }
	LaunchedEffect(group, isTyping) { snapshotFlow(isTyping).collect { if (it) showStart() } }
}

/** Runs [action] when results of another query take the place of the ones shown, but not when the page itself comes back. */
@Composable
private fun OnNewQuery(query: String, action: suspend () -> Unit) {
	var shown by rememberSaveable { mutableStateOf(query) }
	LaunchedEffect(query) {
		if (shown != query) {
			shown = query
			action()
		}
	}
}

@Composable
private fun ResultHeading(title: String, detail: String?, modifier: Modifier = Modifier) {
	Row(modifier.height(HeadingHeight.px), Arrangement.spacedBy(16.px)) {
		Text(title, CrackflixType.RowTitle, Modifier.weight(1f, fill = false).alignByBaseline().semantics { heading() })
		if (detail != null) {
			// Ends well before the clock.
			Text(
				detail.uppercase(),
				mono(400, 14, 1, .1),
				Modifier.widthIn(max = 560.px).alignByBaseline(),
				color = CrackflixTheme.colors.ink(.35f),
			)
		}
	}
}

@Composable
private fun ResultRow(row: MediaRow, query: String, parent: FocusGroup, onEndReached: () -> Unit, onPress: (MediaCard) -> Unit) {
	val group = rememberRowGroup(row)
	val state = rememberLazyListState()
	val metrics = Cards.of(row.style)
	OnNewQuery(query) {
		if (!group.hasFocus) {
			group.reset()
			state.scrollToItem(0)
		}
	}
	Column(Modifier.focusItem(parent, row.id, group), Arrangement.spacedBy(HeadingGap.px)) {
		ResultHeading(row.title, row.detail, Modifier.padding(start = ResultsStart.px, end = 96.px))
		CardStrip(
			count = row.cards.size,
			placeholders = if (row.isLoading && row.cards.isEmpty()) PlaceholderCards else 0,
			keyOf = { row.cards[it].id },
			group = group,
			placement = RowPlacement(ResultsStart, pivot = CardKeyline, clip = ResultsClip),
			width = metrics.width,
			height = metrics.height,
			gap = row.style.gap,
			state = state,
			onEndReached = onEndReached,
			placeholder = { PlaceholderCard(metrics) },
		) { index, origin ->
			val card = row.cards[index]
			MediaCardItem(card, metrics, group, origin = origin) { onPress(card) }
		}
	}
}

/** Where the left edge of the focused card holds still while a row scrolls. */
private const val CardKeyline = 1125
private const val PlaceholderCards = 6

/** Takes the place of the cards of a row whose source failed. The rest of the page keeps working. */
@Composable
private fun RowNotice(row: MediaRow, notice: Notice, parent: FocusGroup, onAction: () -> Unit) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(18.px)
	val group = rememberFocusGroup("row-${row.id}", listOf("action".takeIf { notice.action != null }), owner = null)
	Column(Modifier.padding(start = ResultsStart.px, end = 56.px), Arrangement.spacedBy(HeadingGap.px)) {
		ResultHeading(row.title, row.detail)
		Row(
			Modifier
				.focusItem(parent, row.id, group)
				.focusGroup(group, FocusLayout.Row)
				.fillMaxWidth()
				.height(RowNoticeHeight.px)
				.background(colors.lift(.045f), shape)
				.border(1.px, colors.lift(.08f), shape)
				.padding(horizontal = 28.px)
				.semantics { liveRegion = LiveRegionMode.Polite },
			horizontalArrangement = Arrangement.spacedBy(22.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(notice.kind.icon, 28.px, tint = colors.ink(.55f), strokeWidth = 1.8f)
			Column(Modifier.weight(1f), Arrangement.spacedBy(8.px)) {
				Text(notice.title, rubik(500, 19, 1.25))
				if (notice.message != null) Text(notice.message, rubik(400, 16, 1.35), color = colors.ink(.58f), maxLines = 2)
			}
			if (notice.action != null) {
				SecondaryButton(notice.action, group, "action", size = ButtonSize.Compact, onPress = onAction)
			}
		}
	}
}

/** Stands in for the results while the first ones are on their way. */
@Composable
internal fun ResultsPlaceholder(placement: ResultsPlacement) {
	Column(
		Modifier.padding(top = placement.top.px).fillMaxSize(),
		verticalArrangement = Arrangement.spacedBy(placement.topSpacing.px),
	) {
		Column(Modifier.padding(start = ResultsStart.px, end = 56.px), Arrangement.spacedBy(HeadingGap.px)) {
			ResultHeading(stringResource(R.string.crackflix_search_top_result), detail = null)
			TopResultPlaceholder()
		}
		Row(
			Modifier.padding(start = ResultsStart.px, top = (HeadingHeight + HeadingGap).px).wrapContentWidth(Alignment.Start, unbounded = true),
			horizontalArrangement = Arrangement.spacedBy(RowStyle.Poster.gap.px),
		) {
			repeat(PlaceholderCards) { PlaceholderCard(Cards.Poster) }
		}
	}
}
