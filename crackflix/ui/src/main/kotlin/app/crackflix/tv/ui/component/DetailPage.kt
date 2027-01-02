package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px

/**
 * The detail shell: a full-width backdrop, a breadcrumb that stays put, and sections that scroll as one page.
 *
 * The first section is normally the hero with the actions. Sections nest their own focus groups with
 * `Modifier.focusItem(page, section.id, group)`; [sections] receives that page group.
 *
 * @param keyline where the focused row holds still: 662 on title pages, 561 on people.
 * @param breadcrumbTop top of the breadcrumb: 104 on pages that start with a title logo at the left.
 * @param initialSection section to start in when it is not the first one.
 */
@Composable
fun DetailPage(
	backdrop: Art?,
	breadcrumb: List<String>,
	sections: List<Section>,
	modifier: Modifier = Modifier,
	keyline: Int = 662,
	breadcrumbTop: Int = 96,
	initialSection: String? = null,
	focus: ScreenFocus = rememberScreenFocus(DetailPageGroup),
	state: LazyListState = rememberLazyListState(),
	overlay: @Composable BoxScope.() -> Unit = {},
) {
	FocusScreen(focus, modifier) {
		val page = rememberFocusGroup(DetailPageGroup, sections.focusKeys(), initialKey = initialSection)
		Backdrop(
			backdrop,
			BackdropStyle.Detail,
			Modifier.graphicsLayer {
				// Scrolls away with the page, which is one viewport tall before the first row.
				translationY = if (state.firstVisibleItemIndex > 0) -size.height else -state.firstVisibleItemScrollOffset.toFloat()
			},
		)
		CompositionLocalProvider(LocalPageGroup provides page) {
			PivotColumn(sections, page, VerticalPivot.keyline(keyline), Modifier.fillMaxSize(), state = state)
		}
		ScrolledFade(state)
		Breadcrumb(breadcrumb, Modifier.padding(start = 164.px, top = breadcrumbTop.px))
		BottomFade()
		overlay()
	}
}

/** The focus group of the page a [Section] is on. Attach a section's own group to it with `Modifier.focusItem`. */
val LocalPageGroup = staticCompositionLocalOf<FocusGroup> {
	error("Only available inside DetailPage")
}

/** Id of the focus group that holds all sections of a [DetailPage]. */
const val DetailPageGroup = "page"

/** Keeps the breadcrumb and clock readable once content scrolls underneath. */
@Composable
private fun ScrolledFade(state: LazyListState) {
	val colors = CrackflixTheme.colors
	Box(
		Modifier
			.padding(start = RailWidth.px)
			.fillMaxWidth()
			.height(190.px)
			.graphicsLayer {
				val scrolled = if (state.firstVisibleItemIndex > 0) 1f else state.firstVisibleItemScrollOffset / 160.px.toPx()
				alpha = scrolled.coerceIn(0f, 1f)
			}
			.background(Brush.verticalGradient(0f to colors.ground, .7f to colors.ground, 1f to colors.ground(0f))),
	)
}
