package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.ThumbShape
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.blurRadius
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlinx.coroutines.delay

/** Width of the navigation rail in design pixels. Pages keep their content to the right of it. */
const val RailWidth = 100

/** One entry of a [TabStrip]. A tab without a [label] shows only its icon, like search on the Seerr pages. */
@Immutable
data class Tab(val id: String, val label: String, val icon: CrackflixIcon? = null)

/**
 * The tab strip under a page title. Moving focus does not switch tabs; select does, and focus stays on the tab.
 *
 * @param group created with the tab ids as keys and the selected tab as home key, so focus always enters on the selection.
 */
@Composable
fun TabStrip(
	tabs: List<Tab>,
	selected: String?,
	group: FocusGroup,
	onSelect: (String) -> Unit,
	modifier: Modifier = Modifier,
	width: Int = if (tabs.size <= 2) 350 else 700,
	onExit: (Move) -> Boolean,
) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(14.px)
	Row(
		modifier
			.width(width.px)
			.background(colors.lift(.05f), shape)
			.border(1.px, colors.lift(.08f), shape)
			.padding(6.px)
			.focusGroup(group, FocusLayout.Row, onExit),
		horizontalArrangement = Arrangement.spacedBy(6.px),
	) {
		tabs.forEach { tab ->
			val isSelected = tab.id == selected
			val focused by group.isFocused(tab.id)
			val tint = colors.ink(if (isSelected || focused) 1f else .5f)
			val itemShape = RoundedCornerShape(10.px)
			Box(
				Modifier
					.then(if (tab.icon == null) Modifier.weight(1f) else Modifier.width(46.px))
					.height(46.px)
					.focusItem(group, tab.id)
					.pressable(role = Role.Tab) { onSelect(tab.id) }
					.semantics {
						this.selected = isSelected
						if (tab.icon != null) contentDescription = tab.label
					}
					.focusRing(rememberFocusTransition(focused), itemShape, 10.px)
					.background(if (isSelected) colors.ink(.14f) else colors.ink(0f), itemShape)
					.padding(horizontal = if (tab.icon == null) 10.px else 0.px),
				contentAlignment = Alignment.Center,
			) {
				if (tab.icon != null) Icon(tab.icon, 21.px, tint = tint, strokeWidth = 1.9f)
				else Text(tab.label, CrackflixType.Tab, color = tint)
			}
		}
	}
}

/** One control of a page toolbar. */
@Immutable
data class ToolbarItem(
	val id: String,
	/** Null for plain text between controls. */
	val icon: CrackflixIcon?,
	/** Visible label. Without it the chip is a square icon button described by [description]. */
	val label: String? = null,
	val description: String? = null,
	/** Count shown on an accent fill, such as the number of active filters. */
	val count: Int? = null,
	val enabled: Boolean = true,
	/** Draws a thin line before this item. */
	val startsGroup: Boolean = false,
) {
	/** Text between controls, such as the week that is shown. It cannot be focused. */
	val isStatic: Boolean get() = icon == null
}

/** Keys for the focus group of a [Toolbar]. */
fun List<ToolbarItem>.focusKeys(): List<String?> = map { item -> item.id.takeIf { item.enabled && !item.isStatic } }

/** Sort, filter and view controls at the right of the page header. */
@Composable
fun Toolbar(
	items: List<ToolbarItem>,
	group: FocusGroup,
	onPress: (String) -> Unit,
	modifier: Modifier = Modifier,
	onExit: (Move) -> Boolean,
) {
	Row(
		modifier.focusGroup(group, FocusLayout.Row, onExit),
		horizontalArrangement = Arrangement.spacedBy(10.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		items.forEach { item ->
			if (item.startsGroup) Box(Modifier.padding(horizontal = 4.px).size(1.px, 32.px).background(CrackflixTheme.colors.lift(.12f)))
			ToolbarChip(item, group) { onPress(item.id) }
		}
	}
}

@Composable
fun ToolbarChip(item: ToolbarItem, group: FocusGroup, modifier: Modifier = Modifier, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(item.id)
	val shape = RoundedCornerShape(12.px)
	val tint = colors.ink(if (item.enabled) 1f else .22f)
	Row(
		modifier
			.height(50.px)
			.then(if (item.label == null) Modifier.width(50.px) else Modifier)
			.then(if (item.isStatic) Modifier else Modifier.control(group, item.id, item.enabled, onPress))
			.semantics { item.description?.let { contentDescription = it } }
			.focusRing(rememberFocusTransition(focused), shape, 12.px)
			.background(colors.lift(if (!item.enabled) .03f else if (focused) .16f else .08f), shape)
			.border(1.px, colors.lift(.1f), shape)
			.padding(horizontal = if (item.label == null) 0.px else 19.px),
		horizontalArrangement = Arrangement.spacedBy(9.px, Alignment.CenterHorizontally),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (item.icon != null) Icon(item.icon, 18.px, tint = tint)
		if (item.label != null) Text(item.label, if (item.isStatic) mono(500, 16, 1, .06) else CrackflixType.Chip, color = tint)
		if (item.count != null && item.count > 0) CountPill(item.count.toString())
	}
}

/** Follows the focused item after a short delay, so a quick run across a row does not flicker the header. */
@Composable
fun rememberReflection(focused: Reflection?): Reflection? {
	var shown by remember { mutableStateOf(focused) }
	LaunchedEffect(focused) {
		if (focused == null) return@LaunchedEffect
		// The first item, and richer details of the item already shown, appear at once.
		if (shown != null && shown?.id != focused.id) delay(CrackflixMotion.ReflectionDebounce)
		shown = focused
	}
	return shown ?: focused
}

/** Details of the focused item in one line below the page header. It mirrors focus and can never be focused itself. */
@Composable
fun ReflectionPill(reflection: Reflection?, modifier: Modifier = Modifier, isPinned: Boolean = false) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(16.px)
	Row(
		modifier
			.fillMaxWidth()
			.height(72.px)
			.then(
				if (isPinned) Modifier.dropShadow(shape, cssShadow(y = 20, blur = 44, color = colors.shadow.copy(alpha = .5f)))
					// Posters pass underneath while pinned, so the glass is backed by the page colour.
					.background(colors.ground(.88f), shape)
				else Modifier,
			)
			.background(colors.lift(if (isPinned) .07f else .05f), shape)
			.border(1.px, colors.lift(if (isPinned) .12f else .08f), shape)
			.padding(horizontal = 23.px),
		horizontalArrangement = Arrangement.spacedBy(20.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (reflection == null) return@Row
		val (width, height, corner) = when (reflection.artShape) {
			ThumbShape.Poster -> Triple(32.px, 48.px, RoundedCornerShape(5.px))
			ThumbShape.Landscape -> Triple(70.px, 40.px, RoundedCornerShape(6.px))
			ThumbShape.Circle -> Triple(48.px, 48.px, CircleShape)
		}
		if (reflection.art != null) Artwork(reflection.art, Modifier.size(width, height).clip(corner))
		Text(reflection.title, CrackflixType.PillTitle, Modifier.widthIn(max = 460.px))
		if (reflection.facts.isNotEmpty()) {
			Facts(reflection.facts, rubik(400, 16), color = colors.ink(.6f), gap = 11.px, dot = 3.px)
		}
		MetaChips(reflection.chips, MetaChipSize.Small)
		if (reflection.overview != null) {
			Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
				Text(
					reflection.overview,
					CrackflixType.Supporting,
					Modifier.widthIn(max = 560.px),
					color = colors.ink(.5f),
					maxLines = 2,
					align = TextAlign.End,
				)
			}
		}
	}
}

/** Lets content fade out at an edge it scrolls under, instead of cutting through it. The [modifier] gives place and height. */
@Composable
internal fun EdgeFade(modifier: Modifier, isBottom: Boolean = false, isVisible: () -> Boolean) {
	val colors = CrackflixTheme.colors
	val fade = if (isBottom) {
		Brush.verticalGradient(0f to colors.ground(0f), 1f to colors.ground)
	} else {
		Brush.verticalGradient(0f to colors.ground, 1f to colors.ground(0f))
	}
	Box(modifier.fillMaxWidth().graphicsLayer { alpha = if (isVisible()) 1f else 0f }.background(fade))
}

/** Style for text that sits directly on artwork or on scrolling content: a dark halo keeps it readable. */
@Composable
fun TextStyle.withGroundHalo(): TextStyle {
	val colors = CrackflixTheme.colors
	val density = LocalDensity.current
	return remember(this, colors, density) {
		copy(shadow = with(density) { Shadow(colors.ground(.95f), Offset(0f, 2.px.toPx()), blurRadius(14).px.toPx()) })
	}
}

/** The line along the bottom of a page: what is listed on the left, the position in it on the right. */
@Composable
fun BoxScope.LegendLine(text: String, modifier: Modifier = Modifier, position: String? = null, fraction: Float? = null) {
	val colors = CrackflixTheme.colors
	val style = CrackflixType.Legend.withGroundHalo()
	Row(
		modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = 144.px, end = 80.px, bottom = 26.px),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(text, style, color = colors.ink(.42f))
		Row(horizontalArrangement = Arrangement.spacedBy(18.px), verticalAlignment = Alignment.CenterVertically) {
			if (fraction != null) PositionBar(fraction, 220.px)
			if (position != null) Text(position, style.copy(letterSpacing = TextUnit.Unspecified), color = colors.ink(.42f))
		}
	}
}

@Composable
private fun PositionBar(fraction: Float, width: Dp) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(3.px)
	Box(Modifier.size(width, 4.px).background(colors.lift(.12f), shape)) {
		Box(Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).fillMaxHeight().background(colors.ink(.65f), shape))
	}
}

/** Where a detail page sits in the library: "‹ MOVIES / SALT & IRON". It does not scroll and cannot be focused. */
@Composable
fun Breadcrumb(parts: List<String>, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val style = mono(400, 14, 1, .16).withGroundHalo()
	Row(modifier, horizontalArrangement = Arrangement.spacedBy(12.px), verticalAlignment = Alignment.CenterVertically) {
		Icon(CrackflixIcons.ChevronLeft, 17.px, tint = colors.ink(.5f))
		parts.forEachIndexed { index, part ->
			if (index > 0) Text("/", style, color = colors.ink(.18f))
			Text(part.uppercase(), style, Modifier.widthIn(max = 520.px), color = colors.ink(.5f))
		}
	}
}
