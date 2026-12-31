package app.crackflix.tv.ui.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.theme.DesignHeight
import app.crackflix.tv.ui.theme.px

/**
 * One block of a [PivotColumn]: a row, or the top part of a detail page. Heights are fixed so the page knows where every block
 * is without composing it.
 */
@Immutable
class Section(
	val id: String,
	/** Height in design pixels, including the space below it. */
	val height: Int,
	/** False for blocks without anything to focus, such as a row that is still loading. Vertical moves skip them. */
	val canFocus: Boolean = true,
	val content: @Composable () -> Unit,
)

/** How far a [PivotColumn] scrolls for the focused section, in design pixels. */
fun interface VerticalPivot {
	fun offset(section: Section, start: Int): Int

	companion object {
		/** The focused section always takes the place of the first one: Home, Recommended and Discover. */
		val Top = VerticalPivot { _, start -> start }

		/** The page stays put until a section would sit lower than [y] or run off the screen: detail pages. */
		fun keyline(y: Int) = VerticalPivot { section, start ->
			maxOf(0, start - y, start + section.height - SafeBottom)
		}
	}
}

/** Lowest line content may reach on a television with overscan. */
internal const val SafeBottom = 1026

/**
 * A page of stacked sections that scrolls with focus.
 *
 * @param group created with one key per section, null for sections that cannot take focus. See [focusKeys].
 * @param top where the first section starts, in design pixels from the top of the page.
 * @param clipTop content disappears above this line, below a fixed header.
 */
@Composable
fun PivotColumn(
	sections: List<Section>,
	group: FocusGroup,
	pivot: VerticalPivot,
	modifier: Modifier = Modifier,
	top: Int = 0,
	clipTop: Int = 0,
	state: LazyListState = rememberLazyListState(),
	onExit: (Move) -> Boolean = { false },
) {
	val density = LocalDensity.current
	fun startOf(index: Int): Int {
		var start = 0
		for (position in 0 until index.coerceAtMost(sections.size)) start += sections[position].height
		return start
	}

	val scroller = rememberPivotScroller(state) { index -> with(density) { startOf(index).px.toPx() } }
	SideEffect {
		group.onReveal = { index ->
			sections.getOrNull(index)?.let { section ->
				val offset = pivot.offset(section, startOf(index)).coerceAtLeast(0)
				with(density) { scroller.scrollTo(offset.px.toPx(), DesignHeight.px.toPx()) }
			}
		}
	}

	// The last section can scroll as far up as its pivot asks for.
	val last = sections.lastOrNull()
	val room = last?.let { pivot.offset(it, startOf(sections.lastIndex)) + DesignHeight - top - startOf(sections.size) } ?: 0
	LazyColumn(
		state = state,
		modifier = modifier
			.padding(top = clipTop.px)
			.fillMaxSize()
			.focusGroup(group, FocusLayout.Column, onExit),
		contentPadding = PaddingValues(top = (top - clipTop).px, bottom = room.coerceAtLeast(DesignHeight - SafeBottom).px),
		userScrollEnabled = false,
	) {
		itemsIndexed(sections, key = { _, section -> section.id }) { _, section ->
			Box(Modifier.fillMaxWidth().height(section.height.px)) { section.content() }
		}
	}
}

/** Keys for the focus group of a [PivotColumn]. */
fun List<Section>.focusKeys(): List<String?> = map { section -> section.id.takeIf { section.canFocus } }
