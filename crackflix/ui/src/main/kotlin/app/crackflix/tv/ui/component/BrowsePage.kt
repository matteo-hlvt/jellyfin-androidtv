package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.util.lerp
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.shell.HideClock
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px

/** Text and an optional state chip next to a page title. */
@Immutable
data class PageTitle(
	val text: String,
	/** "383 ITEMS", or where the page gets its data from. */
	val detail: String? = null,
	/** Connection or sync state: "ONLINE · 2 MS". */
	val status: String? = null,
	val statusTone: ChipTone = ChipTone.Green,
	/** Shows a back chevron, for pages opened from another one such as a single genre. */
	val isNested: Boolean = false,
)

/** What is listed on the page, and which item of how many has focus. Shown along the bottom edge. */
@Immutable
data class Legend(
	val text: String,
	val index: Int? = null,
	val total: Int? = null,
	/** Draws the position as a bar as well. Turn it off for lists that fit on the page. */
	val hasTrack: Boolean = true,
)

/** What [BrowsePage] hands to the content below its header. */
@Stable
class BrowseScope internal constructor(val focus: ScreenFocus, val header: HeaderState) {
	/** Pass as `onExit` of the content. Up from the first row goes to the tabs or the toolbar, whichever is closer. */
	fun leave(move: Move): Boolean = move == Move.Up && focus.focusNearest("tabs", "toolbar")
}

/**
 * The library shell: title, tabs, toolbar and detail pill above scrolling content. Favorites, Seerr and the calendar use it too.
 *
 * The content registers a focus group with the id "content". Each tab keeps its own focus and scroll position.
 *
 * @param reflection the item the pill describes; null leaves the pill empty, [hasPill] removes it.
 * @param ambientArt artwork whose colour tints the page when that setting is on.
 */
@Composable
fun BrowsePage(
	title: PageTitle,
	modifier: Modifier = Modifier,
	ambient: Ambient = Ambient.Movies,
	ambientArt: () -> Art? = { null },
	focus: ScreenFocus = rememberScreenFocus("content"),
	header: HeaderState = rememberHeaderState(),
	tabs: List<Tab> = emptyList(),
	selectedTab: String? = null,
	toolbar: List<ToolbarItem> = emptyList(),
	hasPill: Boolean = true,
	reflection: () -> Reflection? = { null },
	legend: () -> Legend? = { null },
	onSelectTab: (String) -> Unit = {},
	onToolbar: (String) -> Unit = {},
	content: @Composable BoxScope.(BrowseScope) -> Unit,
) {
	val host = LocalFocusHost.current
	val scope = BrowseScope(focus, header)
	HideClock(header.isCollapsed)

	FocusScreen(
		focus = focus,
		modifier = modifier,
		onMove = { move ->
			// Reached only while the content has nothing to focus, such as during loading.
			when (move) {
				Move.Up, Move.Down -> !focus.hasActiveItem && (focus.focus("tabs") || focus.focus("toolbar"))
				Move.Left -> !focus.hasActiveItem && host.focusRail()
				Move.Right -> false
			}
		},
	) {
		AmbientLight(ambient, art = ambientArt())

		val tabStates = rememberSaveableStateHolder()
		tabStates.SaveableStateProvider(selectedTab ?: "content") {
			Box(Modifier.fillMaxSize()) { content(scope) }
		}
		CollapsedFade(header)

		Box(
			Modifier.fillMaxWidth().graphicsLayer {
				val fraction = header.fraction()
				alpha = 1f - fraction
				translationY = -fraction * 120.px.toPx()
			},
		) {
			PageTitleRow(title, Modifier.padding(start = 144.px, top = 56.px))
			if (tabs.isNotEmpty()) {
				val group = rememberFocusGroup("tabs", tabs.map { it.id }, homeKey = selectedTab)
				TabStrip(tabs, selectedTab, group, onSelectTab, Modifier.padding(start = 144.px, top = 124.px)) { move ->
					when (move) {
						Move.Down -> focus.focus("content") || focus.focus("toolbar")
						Move.Left -> host.focusRail()
						Move.Right -> focus.focus("toolbar")
						Move.Up -> false
					}
				}
			}
			if (toolbar.isNotEmpty()) {
				val group = rememberFocusGroup("toolbar", toolbar.focusKeys())
				Toolbar(toolbar, group, onToolbar, Modifier.align(Alignment.TopEnd).padding(end = 56.px, top = 128.px)) { move ->
					when (move) {
						Move.Down -> focus.focus("content")
						Move.Left -> focus.focus("tabs")
						else -> false
					}
				}
			}
		}

		if (hasPill) {
			// A tab that is still loading must not show the item of the previous one.
			key(selectedTab) { Pill(reflection, header, Modifier.padding(start = 144.px, end = 56.px)) }
		}
		BottomFade(end = 52)
		LegendSlot(legend)
	}
}

@Composable
private fun PageTitleRow(title: PageTitle, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	Row(modifier, Arrangement.spacedBy(18.px)) {
		if (title.isNested) {
			Icon(CrackflixIcons.ChevronLeft, 26.px, Modifier.align(Alignment.CenterVertically), tint = colors.ink(.5f))
		}
		Text(title.text, CrackflixType.PageTitle, Modifier.alignByBaseline().widthIn(max = 1000.px).semantics { heading() })
		if (title.detail != null) Text(title.detail.uppercase(), CrackflixType.PageCount, Modifier.alignByBaseline(), color = colors.ink(.4f))
		if (title.status != null) {
			TintedChip(
				title.status.uppercase(),
				title.statusTone,
				Modifier.padding(top = 16.px),
				height = 26,
				style = mono(500, 11, 1, .08),
			)
		}
	}
}

/**
 * Reads the reflection here, so a focus move redraws the pill and not the page around it.
 *
 * @param top where it sits while the header is shown.
 */
@Composable
internal fun Pill(reflection: () -> Reflection?, header: HeaderState, modifier: Modifier, top: Int = PillTop) {
	ReflectionPill(
		rememberReflection(reflection()),
		modifier.offset { IntOffset(0, lerp(top.toFloat(), CollapsedPillTop, header.fraction()).px.roundToPx()) },
		isPinned = header.isCollapsed,
	)
}

@Composable
private fun BoxScope.LegendSlot(legend: () -> Legend?) {
	val current = legend() ?: return
	val index = current.index
	val total = current.total
	LegendLine(
		text = current.text.uppercase(),
		position = if (index != null && total != null) "${index + 1} / $total" else null,
		fraction = if (current.hasTrack && index != null && total != null && total > 1) index / (total - 1f) else null,
	)
}

/** Keeps the pinned pill readable while rows pass underneath. */
@Composable
internal fun CollapsedFade(header: HeaderState) {
	val colors = CrackflixTheme.colors
	Box(
		Modifier
			.padding(start = RailWidth.px)
			.fillMaxWidth()
			.height(170.px)
			.graphicsLayer { alpha = header.fraction() }
			.background(Brush.verticalGradient(0f to colors.ground(.9f), .55f to colors.ground(.66f), 1f to colors.ground(0f))),
	)
}

private const val PillTop = 204
private const val CollapsedPillTop = 54f
