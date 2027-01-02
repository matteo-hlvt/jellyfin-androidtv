package app.crackflix.tv.ui.component

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayer
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.shell.Overlay
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * A dialog in the middle of the screen. It takes every key until it is closed and then gives focus back to the control that had
 * it. Regions inside use [rememberFocusGroup] as on any page; [entry] names the one to start in.
 */
@Composable
fun Dialog(
	title: String,
	onDismiss: () -> Unit,
	modifier: Modifier = Modifier,
	width: Int = 720,
	entry: String = "list",
	content: @Composable ColumnScope.(ScreenFocus) -> Unit,
) {
	Overlay {
		val focus = rememberScreenFocus(entry)
		val colors = CrackflixTheme.colors
		val shape = RoundedCornerShape(22.px)
		BackHandler(onBack = onDismiss)
		FocusScreen(focus, layer = FocusLayer.Overlay) {
			Column(
				modifier
					.align(Alignment.Center)
					.width(width.px)
					.semantics { paneTitle = title }
					.dropShadow(shape, cssShadow(y = 44, blur = 120, color = colors.shadow.copy(alpha = .7f)))
					.dropShadow(shape, cssShadow(blur = 90, color = CrackflixPalette.Cyan.copy(alpha = .06f)))
					.background(colors.modal, shape)
					.border(1.px, colors.lift(.11f), shape)
					.padding(start = 30.px, top = 30.px, end = 30.px, bottom = 24.px),
				content = { content(focus) },
			)
		}
	}
}

/**
 * Moves a dialog up while the on-screen keyboard is open, to the middle of what is left of the screen, but never past the top edge.
 *
 * @param isTyping the dialog has asked for the keyboard. Older televisions do not report how much of the screen it covers. Then
 * it is taken to be the lower half.
 */
@Composable
internal fun Modifier.aboveKeyboard(isTyping: Boolean): Modifier {
	val keyboard = WindowInsets.ime
	val motion = tween<Float>(CrackflixMotion.Scroll, easing = CrackflixMotion.Arrive)
	val typing by animateFloatAsState(if (isTyping) 1f else 0f, motion, label = "keyboard")
	return layout { measurable, constraints ->
		val dialog = measurable.measure(constraints)
		layout(dialog.width, dialog.height) {
			val room = (constraints.maxHeight - dialog.height) / 2 - 40.px.roundToPx()
			val covered = maxOf(keyboard.getBottom(this@layout), (constraints.maxHeight / 2 * typing).toInt())
			dialog.place(0, -minOf(covered / 2, room.coerceAtLeast(0)))
		}
	}
}

/** One choice in an [OptionSheet]. */
@Immutable
data class Option(
	val id: String,
	val label: String,
	val detail: String? = null,
	val value: String? = null,
	val icon: CrackflixIcon? = null,
	val enabled: Boolean = true,
	/** Shows a switch in this position. */
	val toggled: Boolean? = null,
	/** Points at the sheet that select opens. */
	val hasMore: Boolean = false,
)

/**
 * A list to choose from: sort orders, filters, versions, tracks and the "more" menu.
 *
 * @param selected ids that carry a check mark. Null for menus, where the options are actions rather than values.
 * @param footer controls below the list, in a focus region of their own.
 */
@Composable
fun OptionSheet(
	title: String,
	options: List<Option>,
	onSelect: (String) -> Unit,
	onDismiss: () -> Unit,
	modifier: Modifier = Modifier,
	kicker: String? = null,
	selected: Set<String>? = null,
	width: Int = 620,
	footer: (@Composable ColumnScope.(ScreenFocus) -> Unit)? = null,
) {
	Dialog(title, onDismiss, modifier, width) { focus ->
		if (kicker != null) Kicker(kicker, Modifier.padding(bottom = 12.px))
		Text(title, rubik(600, 30, 1.1, -.014), Modifier.padding(bottom = 22.px), maxLines = 2)
		val group = rememberFocusGroup("list", options.map { option -> option.id.takeIf { option.enabled } })
		OptionList(options, group, selected, onExit = { it == Move.Down && footer != null && focus.focus("footer") }, onSelect = onSelect)
		footer?.invoke(this, focus)
	}
}

/** The scrolling list of an [OptionSheet], for dialogs that put more around it. */
@Composable
fun OptionList(
	options: List<Option>,
	group: FocusGroup,
	selected: Set<String>?,
	modifier: Modifier = Modifier,
	size: ListRowSize = ListRowSize.Regular,
	visibleRows: Int = 9,
	onExit: (Move) -> Boolean = { false },
	onSelect: (String) -> Unit,
) {
	val density = LocalDensity.current
	val state = rememberLazyListState()
	val gap = 5
	fun heightOf(option: Option) = size.height + (if (option.detail != null) 4 else 0) + gap
	fun startOf(index: Int): Int = options.take(index).sumOf(::heightOf)
	val height = visibleRows * (size.height + gap)
	val scroller = rememberPivotScroller(state) { index -> with(density) { startOf(index).px.toPx() } }
	SideEffect {
		group.onReveal = { index ->
			with(density) { scroller.scrollTo((startOf(index) - PivotRow * (size.height + gap)).coerceAtLeast(0).px.toPx(), height.px.toPx()) }
		}
	}
	LazyColumn(
		state = state,
		// The padding leaves room for the focus ring, which the list would clip otherwise.
		modifier = modifier.fillMaxWidth().heightIn(max = height.px).focusGroup(group, FocusLayout.Column, onExit),
		contentPadding = PaddingValues(vertical = 4.px),
		verticalArrangement = Arrangement.spacedBy(gap.px),
		userScrollEnabled = false,
	) {
		items(options, key = { it.id }) { option ->
			val isSelected = selected?.contains(option.id)
			ListRow(
				label = option.label,
				group = group,
				key = option.id,
				size = size,
				icon = option.icon,
				detail = option.detail,
				value = option.value,
				enabled = option.enabled,
				hasMore = option.hasMore,
				stateText = if (isSelected == true) stringResource(R.string.crackflix_state_selected) else null,
				toggled = option.toggled,
				trailing = if (isSelected == true) ({ SelectedMark() }) else null,
			) { onSelect(option.id) }
		}
	}
}

/** Rows above the focused one that stay in view while a long list scrolls. */
private const val PivotRow = 3

@Composable
private fun SelectedMark() {
	Box { Icon(CrackflixIcons.Check, 20.px, tint = CrackflixTheme.colors.chipCyan.text, strokeWidth = 2.6f) }
}

/** The buttons at the bottom of a dialog, below a hairline, with an optional note on the left. */
@Composable
fun DialogFooter(
	group: FocusGroup,
	modifier: Modifier = Modifier,
	note: String? = null,
	onExit: (Move) -> Boolean = { false },
	buttons: @Composable RowScope.() -> Unit,
) {
	val colors = CrackflixTheme.colors
	Column(modifier.fillMaxWidth().padding(top = 16.px)) {
		Box(Modifier.fillMaxWidth().background(colors.lift(.09f)).padding(top = 1.px))
		Row(
			Modifier.fillMaxWidth().padding(top = 20.px).focusGroup(group, FocusLayout.Row, onExit),
			horizontalArrangement = Arrangement.spacedBy(14.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Text(note?.uppercase() ?: "", mono(400, 14, 1, .08), Modifier.weight(1f), color = colors.ink(.4f))
			buttons()
		}
	}
}
