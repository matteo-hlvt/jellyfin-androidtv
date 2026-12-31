package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** A small uppercase label above a group of controls or inside a panel. */
@Composable
fun Kicker(text: String, modifier: Modifier = Modifier, size: Double = 11.0) {
	Text(text.uppercase(), mono(500, size, 1, .14), modifier, color = CrackflixTheme.colors.ink(.4f))
}

/** Translucent card behind a group of facts or controls. */
@Composable
fun GlassPanel(
	modifier: Modifier = Modifier,
	radius: Int = 18,
	fill: Float = .055f,
	hairline: Float = .09f,
	content: @Composable ColumnScope.() -> Unit,
) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(radius.px)
	Column(modifier.background(colors.lift(fill), shape).border(1.px, colors.lift(hairline), shape), content = content)
}

/** The panel at the right of a detail page: a kicker with a state chip above a list of facts. */
@Composable
fun FactPanel(
	kicker: String,
	modifier: Modifier = Modifier,
	chip: String? = null,
	chipTone: ChipTone = ChipTone.Green,
	content: @Composable ColumnScope.() -> Unit,
) {
	GlassPanel(modifier.width(442.px)) {
		Column(Modifier.padding(start = 27.px, top = 25.px, end = 27.px, bottom = 27.px)) {
			Row(
				Modifier.fillMaxWidth().height(30.px),
				horizontalArrangement = Arrangement.SpaceBetween,
				verticalAlignment = Alignment.CenterVertically,
			) {
				Kicker(kicker, size = 10.5)
				if (chip != null) TintedChip(chip.uppercase(), chipTone, height = 28)
			}
			content()
		}
	}
}

/** One fact in a [FactPanel], separated from the one above it by a hairline. */
@Composable
fun FactRow(label: String, value: String, modifier: Modifier = Modifier, icon: CrackflixIcon? = null) {
	FactRow(label, modifier, icon) {
		Text(value, rubik(500, 15), Modifier.weight(1f, fill = false), align = TextAlign.End)
	}
}

@Composable
fun FactRow(
	label: String,
	modifier: Modifier = Modifier,
	icon: CrackflixIcon? = null,
	value: @Composable RowScope.() -> Unit,
) {
	val colors = CrackflixTheme.colors
	Column(modifier.fillMaxWidth()) {
		Box(Modifier.fillMaxWidth().height(1.px).background(colors.lift(.08f)))
		Row(
			Modifier.fillMaxWidth().height(44.px),
			horizontalArrangement = Arrangement.SpaceBetween,
			verticalAlignment = Alignment.CenterVertically,
		) {
			Row(horizontalArrangement = Arrangement.spacedBy(11.px), verticalAlignment = Alignment.CenterVertically) {
				if (icon != null) Icon(icon, 17.px, tint = colors.ink(.5f))
				Text(label, rubik(400, 15), Modifier.padding(end = 18.px), color = colors.ink(.55f))
			}
			value()
		}
	}
}

internal val NoticeKind.icon: CrackflixIcon
	get() = when (this) {
		NoticeKind.Empty -> CrackflixIcons.Film
		NoticeKind.Offline -> CrackflixIcons.WifiOff
		NoticeKind.Error -> CrackflixIcons.TriangleAlert
		NoticeKind.Locked -> CrackflixIcons.Lock
		NoticeKind.NoResults -> CrackflixIcons.SearchX
	}

/**
 * Takes the place of content that is empty, failed or not available. Its action is a focus region of its own, by default the
 * same one the content would have been, so the page keeps working with the D-pad.
 */
@Composable
fun NoticePanel(
	notice: Notice,
	modifier: Modifier = Modifier,
	groupId: String = "content",
	onExit: (Move) -> Boolean = { false },
	onAction: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	Column(
		modifier.fillMaxSize().semantics { liveRegion = LiveRegionMode.Polite },
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.Center,
	) {
		Box(
			Modifier.size(92.px).background(colors.lift(.06f), CircleShape).border(1.px, colors.lift(.1f), CircleShape),
			contentAlignment = Alignment.Center,
		) {
			Icon(notice.kind.icon, 38.px, tint = colors.ink(.62f), strokeWidth = 1.7f)
		}
		Text(
			notice.title,
			rubik(600, 34, 1.15, -.014),
			Modifier.padding(top = 28.px).widthIn(max = 900.px),
			maxLines = 2,
			align = TextAlign.Center,
		)
		if (notice.message != null) {
			Text(
				notice.message,
				rubik(400, 18, 1.55),
				Modifier.padding(top = 14.px).widthIn(max = 720.px),
				color = colors.ink(.6f),
				maxLines = 4,
				align = TextAlign.Center,
			)
		}
		if (notice.action != null) {
			val group = rememberFocusGroup(groupId, listOf("action"))
			Row(Modifier.padding(top = 32.px).focusGroup(group, FocusLayout.Row, onExit)) {
				PrimaryButton(notice.action, group, "action", onPress = onAction)
			}
		}
	}
}
