package app.crackflix.tv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.detail.rememberPivotScroller
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Heading of the recent searches. */
@Composable
internal fun RecentHeading(modifier: Modifier = Modifier) = Text(
	stringResource(R.string.crackflix_search_recent).uppercase(),
	mono(400, 12, 1, .14),
	modifier.semantics { heading() },
	color = CrackflixTheme.colors.ink(.34f),
)

/** Forgets all recent searches. The label lines up with the keyboard; its focus ring reaches a little further out. */
@Composable
internal fun ClearRecentButton(onPress: () -> Unit, modifier: Modifier = Modifier, onExit: (Move) -> Boolean) {
	val colors = CrackflixTheme.colors
	val group = rememberFocusGroup(ClearRecentRegion, listOf("button"))
	val focused by group.isFocused("button")
	val shape = RoundedCornerShape(9.px)
	val tint = colors.ink(if (focused) 1f else .34f)
	val description = stringResource(R.string.crackflix_search_recent_clear_description)
	Box(modifier.offset(x = 10.px, y = (-8).px).focusGroup(group, FocusLayout.Row, onExit)) {
		Row(
			Modifier
				.height(29.px)
				.focusItem(group, "button")
				.pressable(onPress = onPress)
				.focusRing(rememberFocusTransition(focused), shape, 9.px)
				.then(if (focused) Modifier.background(colors.lift(.16f), shape) else Modifier)
				.padding(horizontal = 10.px),
			horizontalArrangement = Arrangement.spacedBy(7.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(CrackflixIcons.X, 13.px, tint = tint)
			Text(
				stringResource(R.string.crackflix_search_recent_clear).uppercase(),
				mono(400, 12, 1, .12),
				Modifier.clearAndSetSemantics { contentDescription = description },
				color = tint,
			)
		}
	}
}

/** Room for the focus ring around the chips, which would be cut off at the edge of the scrolling area otherwise. */
private const val RingRoom = 4

/** Earlier searches. The row scrolls just far enough to show the focused one. */
@Composable
internal fun RecentChips(
	recent: List<String>,
	group: FocusGroup,
	modifier: Modifier = Modifier,
	onSelect: (String) -> Unit,
	onExit: (Move) -> Boolean,
) {
	val state = rememberScrollState()
	val scroller = rememberPivotScroller(state)
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	val places = remember { mutableMapOf<String, Rect>() }
	SideEffect {
		group.onReveal = reveal@{ index ->
			val place = places[recent.getOrNull(index)] ?: return@reveal
			val viewport = state.viewportSize.toFloat()
			// Placement counts from the left, scrolling from the start of the row.
			val content = state.maxValue + viewport
			val start = if (isRtl) content - place.right else place.left
			val end = if (isRtl) content - place.left else place.right
			val target = state.value.toFloat().coerceAtMost(start).coerceAtLeast(end - viewport)
			scroller.scrollTo(target.coerceIn(0f, state.maxValue.toFloat()), viewport)
		}
	}
	Row(
		modifier
			.requiredWidth((KeyGridWidth + RingRoom * 2).px)
			.horizontalScroll(state, enabled = false)
			.focusGroup(group, FocusLayout.Row, onExit)
			.padding(vertical = RingRoom.px),
		horizontalArrangement = Arrangement.spacedBy((10 - RingRoom * 2).px),
	) {
		recent.forEach { text ->
			RecentChip(text, group, Modifier.onPlaced { places[text] = it.boundsInParent() }.padding(horizontal = RingRoom.px)) { onSelect(text) }
		}
	}
}

@Composable
private fun RecentChip(text: String, group: FocusGroup, modifier: Modifier, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(text)
	val shape = RoundedCornerShape(13.px)
	val description = stringResource(R.string.crackflix_search_recent_description, text)
	Row(
		modifier
			.height(52.px)
			.focusItem(group, text)
			.pressable(onPress = onPress)
			.focusRing(rememberFocusTransition(focused), shape, 13.px)
			.background(colors.lift(if (focused) .16f else .055f), shape)
			.border(1.px, colors.lift(.08f), shape)
			.padding(horizontal = 19.px),
		horizontalArrangement = Arrangement.spacedBy(10.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(CrackflixIcons.History, 15.px, tint = colors.ink(if (focused) .7f else .36f))
		Text(
			text,
			rubik(400, 17),
			Modifier.widthIn(max = 320.px).clearAndSetSemantics { contentDescription = description },
			color = colors.ink(if (focused) 1f else .74f),
		)
	}
}
