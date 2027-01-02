package app.crackflix.tv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * What the keys do besides moving.
 *
 * @property select null where OK does nothing.
 * @property leavesPane false while the pane has nothing to focus, so there is no way in and none back.
 */
internal data class LegendKeys(
	val changesValue: Boolean = false,
	val select: String? = null,
	val resets: Boolean = false,
	val leavesPane: Boolean = true,
)

/** The keys for one control of this unit. */
@Composable
internal fun PaneUnit.legend(key: String?): LegendKeys = when (content) {
	is UnitContent.Row -> LegendKeys(content.row.steps, content.row.selectLabel, content.row.canReset)
	is UnitContent.Banner -> LegendKeys(select = content.notice.action)
	is UnitContent.Change -> LegendKeys()
	is UnitContent.Block -> when (content.block) {
		is UpdateBlock -> LegendKeys(select = content.block.status.actionFor(key)?.let { stringResource(it.label) })
		is ThemeBlock, is AccentBlock -> LegendKeys(select = stringResource(R.string.crackflix_settings_legend_select))
		else -> LegendKeys()
	}
}

private fun UpdateStatus.actionFor(key: String?): UpdateAction? = actions.firstOrNull { updateKey(actions, it) == key }

/** The keys of a whole pane, shown until one of its rows has focus. */
@Composable
internal fun PaneLayout.legend(): LegendKeys {
	val rows = elements.mapNotNull { ((it as? PaneUnit)?.content as? UnitContent.Row)?.row }.filter { it.enabled }
	val first = entry?.let(::unitOf)
	val select = if ((first?.content as? UnitContent.Block)?.block is UpdateBlock) first.legend(entry).select else null
	return LegendKeys(
		changesValue = rows.any { it.steps },
		select = select ?: stringResource(R.string.crackflix_settings_legend_select).takeIf { keys.isNotEmpty() },
		resets = rows.any { it.canReset },
		leavesPane = keys.isNotEmpty(),
	)
}

private val SettingsRow.selectLabel: String?
	@Composable get() = when (this) {
		is ToggleRow -> stringResource(
			if (checked) R.string.crackflix_settings_legend_turn_off else R.string.crackflix_settings_legend_turn_on,
		)
		is ChoiceRow -> stringResource(R.string.crackflix_settings_legend_choose)
		is SliderRow -> null
		is UsageRow -> button
		is ActionRow -> button ?: stringResource(R.string.crackflix_settings_legend_select)
	}

/** The line along the bottom: what each key does, and a [note] at the end. */
@Composable
internal fun BoxScope.SettingsLegend(keys: LegendKeys, note: String?) {
	val colors = CrackflixTheme.colors
	Column(
		Modifier
			.align(Alignment.BottomStart)
			.fillMaxWidth()
			.padding(start = 144.px, end = 80.px, bottom = 26.px)
			.clearAndSetSemantics {},
	) {
		Box(Modifier.fillMaxWidth().height(1.px).background(colors.lift(.07f)))
		Row(Modifier.fillMaxWidth().padding(top = 22.px), Arrangement.spacedBy(30.px), Alignment.CenterVertically) {
			LegendKey(stringResource(R.string.crackflix_settings_legend_move)) { IconCap(CrackflixIcons.Move) }
			if (keys.changesValue) {
				LegendKey(stringResource(R.string.crackflix_settings_legend_change)) {
					Row(horizontalArrangement = Arrangement.spacedBy(4.px)) {
						IconCap(CrackflixIcons.ChevronLeft)
						IconCap(CrackflixIcons.ChevronRight)
					}
				}
			}
			if (keys.select != null) LegendKey(keys.select) { TextCap(stringResource(R.string.crackflix_settings_key_ok)) }
			if (keys.leavesPane) {
				LegendKey(stringResource(R.string.crackflix_settings_legend_back)) {
					TextCap(stringResource(R.string.crackflix_settings_key_back))
				}
			}
			if (keys.resets) {
				LegendKey(stringResource(R.string.crackflix_settings_legend_reset)) {
					TextCap(stringResource(R.string.crackflix_settings_key_menu))
				}
			}
			if (note != null) {
				Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
					Text(note.uppercase(), mono(400, 13), color = colors.ink(.28f))
				}
			}
		}
	}
}

@Composable
private fun LegendKey(label: String, cap: @Composable RowScope.() -> Unit) {
	Row(horizontalArrangement = Arrangement.spacedBy(9.px), verticalAlignment = Alignment.CenterVertically) {
		cap()
		Text(label, rubik(400, 13), color = CrackflixTheme.colors.ink(.45f))
	}
}

@Composable
private fun IconCap(icon: CrackflixIcon) {
	Box(Modifier.size(32.px).keycap(), contentAlignment = Alignment.Center) {
		Icon(icon, 15.px, tint = CrackflixTheme.colors.ink(.8f))
	}
}

@Composable
private fun TextCap(text: String) {
	Box(Modifier.height(32.px).keycap().padding(horizontal = 12.px), contentAlignment = Alignment.Center) {
		Text(text, mono(500, 11), color = CrackflixTheme.colors.ink(.8f))
	}
}

@Composable
private fun Modifier.keycap(): Modifier {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(8.px)
	return background(colors.lift(.07f), shape).border(1.px, colors.lift(.12f), shape)
}
