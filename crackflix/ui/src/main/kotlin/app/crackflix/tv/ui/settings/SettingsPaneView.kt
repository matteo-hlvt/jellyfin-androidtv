package app.crackflix.tv.ui.settings

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.EdgeFade
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.PivotScroller
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.move
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.DesignHeight
import app.crackflix.tv.ui.theme.px

/** The values of one section and the footer that explains the keys for the focused one. */
@Composable
internal fun BoxScope.SettingsPaneView(section: SettingsSection, focus: ScreenFocus, actions: SettingsActions) {
	val pane = section.pane
	val title = stringResource(section.id.label)
	val frame = Modifier.semantics { paneTitle = title }
	val toList = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Move.Right else Move.Left
	when {
		!pane.isEmpty -> PaneContent(section, focus, actions, frame)
		pane.isLoading -> {
			PanePlaceholder(frame.padding(start = PaneStart.px, top = PaneTop.px))
			SettingsLegend(LegendKeys(leavesPane = false), note = null)
		}

		pane.notice != null -> {
			NoticePanel(
				pane.notice,
				frame.padding(start = PaneStart.px, top = PaneTop.px, end = 80.px, bottom = PaneBottom.px),
				groupId = Pane,
				onExit = { it == toList && focus.focus(Sections) },
			) { actions.onNotice(section.id) }
			SettingsLegend(LegendKeys(select = pane.notice.action, leavesPane = pane.notice.action != null), note = null)
		}
	}
}

@Composable
private fun BoxScope.PaneContent(section: SettingsSection, focus: ScreenFocus, actions: SettingsActions, modifier: Modifier) {
	val pane = section.pane
	val layout = remember(pane) { layoutPane(pane) }
	val group = rememberFocusGroup(Pane, layout.keys, initialKey = layout.entry)
	var openRow by rememberSaveable { mutableStateOf<String?>(null) }
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	val scroll = rememberScrollState()
	val scroller = rememberPaneScroller(scroll)
	val density = LocalDensity.current
	SideEffect {
		group.onReveal = { index ->
			layout.keys.getOrNull(index)?.let(layout::unitOf)?.let { unit ->
				with(density) { scroller.scrollTo(layout.scrollFor(unit).px.toPx(), DesignHeight.px.toPx()) }
			}
		}
	}

	// Coming back from the list starts at the first row again.
	val isListActive = focus.isActive(Sections)
	LaunchedEffect(isListActive) {
		if (isListActive) {
			group.reset()
			scroller.scrollTo(0f, with(density) { DesignHeight.px.toPx() })
		}
	}

	val top = if (layout.pinned != null) PaneLayout.PinnedHeight else 0
	Box(
		modifier
			.padding(start = PaneStart.px, top = (ClipTop + top).px, end = 80.px, bottom = PaneBottom.px)
			.fillMaxSize()
			.onKeyEvent { event ->
				val unit = group.keys.getOrNull(group.currentIndex)?.let(layout::unitOf)
				val row = (unit?.content as? UnitContent.Row)?.row
				if (event.key == Key.Menu) {
					if (event.isDown && row?.canReset == true) actions.onReset(row.id)
					return@onKeyEvent true
				}
				val pressed = event.move ?: return@onKeyEvent false
				if (!event.isDown) return@onKeyEvent false
				val move = if (isRtl) pressed.mirrored() else pressed
				val changesValue = row != null && row.steps && (move == Move.Left || move == Move.Right)
				if (changesValue && actions.step(row, if (move == Move.Left) -1 else 1)) return@onKeyEvent true
				// A key held to reach the end of a scale must not run on into the next region.
				if (changesValue && event.nativeKeyEvent.repeatCount > 0) return@onKeyEvent true

				val next = group.keys.getOrNull(group.currentIndex)?.let { layout.next(it, move) }
				if (next != null) group.focus(next) else if (move == Move.Left) focus.focus(Sections)
				true
			}
			.verticalScroll(scroll, enabled = false),
	) {
		Box(Modifier.padding(top = (PaneTop - ClipTop).px, bottom = 13.px).fillMaxWidth().height(layout.height.px)) {
			layout.elements.forEach { element ->
				PaneElementView(element, group, actions, section.id, onOpen = { openRow = it })
			}
		}
	}

	val edges = Modifier.padding(start = (PaneStart - 24).px, end = 56.px)
	EdgeFade(edges.padding(top = (ClipTop + top).px).height((PaneTop - ClipTop).px)) { scroll.canScrollBackward }
	EdgeFade(edges.align(Alignment.BottomStart).padding(bottom = PaneBottom.px).height((PaneTop - ClipTop).px), isBottom = true) {
		scroll.canScrollForward
	}
	if (layout.pinned is SubtitlePreviewBlock) {
		SubtitlePreview(
			layout.pinned.look,
			Modifier.padding(start = PaneStart.px, top = PaneTop.px).size(PaneLayout.Width.px, PreviewHeight.px),
		)
	}

	val unit = group.focusedKey?.let(layout::unitOf)
	SettingsLegend(if (unit != null) unit.legend(group.focusedKey) else layout.legend(), note = pane.footerNote())

	val row = openRow?.let(layout::unitOf)?.content as? UnitContent.Row
	if (row != null) RowDialog(row.row, actions, onDismiss = { openRow = null })
}

@Composable
private fun PaneElementView(
	element: PaneElement,
	group: FocusGroup,
	actions: SettingsActions,
	section: SettingsSectionId,
	onOpen: (String) -> Unit,
) {
	val colors = CrackflixTheme.colors
	val place = Modifier.offset(element.x.px, element.y.px).size(element.width.px, element.height.px)
	when (element) {
		is PaneTitle -> Kicker(element.text, place.semantics { heading() })
		is PanePanel -> {
			val shape = RoundedCornerShape(18.px)
			Box(place.background(colors.lift(.04f), shape).border(1.px, colors.lift(.08f), shape))
		}

		is PaneUnit -> when (val content = element.content) {
			is UnitContent.Row -> SettingRow(content, group, place) { actions.press(content.row, onOpen) }
			is UnitContent.Block -> SettingBlock(content.block, element, group, actions, place)
			is UnitContent.Change -> ChangeCard(content.change, place.readable(element, group))
			is UnitContent.Banner -> NoticeBanner(content.notice, group, place) { actions.onNotice(section) }
		}
	}
}

/** What select does on a row. */
private fun SettingsActions.press(row: SettingsRow, onOpen: (String) -> Unit) {
	when (row) {
		is ToggleRow -> onToggle(row.id, !row.checked)
		is ChoiceRow -> onOpen(row.id)
		is SliderRow -> Unit
		is ActionRow -> if (row.confirmation != null) onOpen(row.id) else onAction(row.id)
		is UsageRow -> if (row.confirmation != null) onOpen(row.id) else onAction(row.id)
	}
}

/** Whether Left and Right change the value of this row. */
internal val SettingsRow.steps: Boolean get() = this is SliderRow || this is ChoiceRow && canStep && options.size > 1

/** Moves the value of [row] by one step. Returns false at the end of its scale. */
private fun SettingsActions.step(row: SettingsRow, step: Int): Boolean {
	when (row) {
		is SliderRow -> {
			val position = row.position + step
			if (position !in 0 until row.steps) return false
			onSlide(row.id, position)
		}

		is ChoiceRow -> {
			val option = row.options.getOrNull(row.selectedIndex + step) ?: return false
			onChoose(row.id, option.id)
		}

		else -> return false
	}
	return true
}

/** Whether there is a setting to save in this pane. */
@Composable
private fun SettingsPane.footerNote(): String? {
	val hasValues = (groups + end).any { group ->
		group.blocks.any { it is ToggleRow || it is ChoiceRow || it is SliderRow || it is ThemeBlock || it is AccentBlock }
	}
	return note ?: if (hasValues) stringResource(R.string.crackflix_settings_saved) else null
}

@Composable
private fun rememberPaneScroller(state: ScrollState): PivotScroller {
	val scope = rememberCoroutineScope()
	val pace = LocalFocusHost.current.pace
	val instant = CrackflixTheme.appearance.reduceMotion
	return remember(state, scope, pace, instant) {
		PivotScroller(scope, state, pace, instant, offset = { state.value.toFloat() }, jump = { state.scrollTo(it.toInt()) })
	}
}

@Composable
private fun PanePlaceholder(modifier: Modifier) {
	val description = stringResource(R.string.crackflix_settings_loading)
	val colors = CrackflixTheme.colors
	Column(modifier.semantics { contentDescription = description }) {
		Box(Modifier.size(120.px, 11.px).background(colors.lift(.06f), RoundedCornerShape(4.px)))
		Column(Modifier.padding(top = 20.px), Arrangement.spacedBy(10.px)) {
			repeat(5) { Box(Modifier.width(PaneLayout.Width.px).height(86.px).background(colors.lift(.035f), RoundedCornerShape(14.px))) }
		}
	}
}

internal fun Move.mirrored(): Move = when (this) {
	Move.Left -> Move.Right
	Move.Right -> Move.Left
	else -> this
}

private const val PaneStart = 534
private const val PaneTop = 150

/** Rows disappear above this line, just below the page title. */
private const val ClipTop = 128

/** Room for the legend below the pane. */
private const val PaneBottom = 81
