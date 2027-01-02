package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.icon.TomatoIcon
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Size of the chips in a [MetaChips] row, without the hairline around tinted and large chips. */
enum class MetaChipSize(
	internal val height: Int,
	internal val padding: Int,
	internal val radius: Int,
	internal val icon: Int,
	internal val valueText: Int,
	internal val labelText: Int,
	internal val sourceText: Int,
	internal val gap: Int,
) {
	/** Heroes and detail pages. */
	Large(36, 13, 9, 15, 15, 13, 10, 8),

	/** Pills and result cards. */
	Small(30, 10, 8, 13, 13, 12, 9, 7),
}

/** A row of facts about an item: scores, formats and state. */
@Composable
fun MetaChips(chips: List<MetaChip>, size: MetaChipSize, modifier: Modifier = Modifier) {
	Row(modifier, horizontalArrangement = Arrangement.spacedBy(size.gap.px), verticalAlignment = Alignment.CenterVertically) {
		chips.forEach { MetaChipView(it, size) }
	}
}

@Composable
private fun MetaChipView(chip: MetaChip, size: MetaChipSize) {
	val colors = CrackflixTheme.colors
	val value = rubik(500, size.valueText)
	val labelText = rubik(500, size.labelText)
	when (chip) {
		is MetaChip.Stars -> ScoreChip(size, stringResource(R.string.crackflix_score_community, chip.value)) {
			Icon(CrackflixIcons.Star, size.icon.px, tint = CrackflixPalette.Star)
			Text(chip.value, value)
		}

		is MetaChip.Tmdb -> ScoreChip(size, stringResource(R.string.crackflix_score_tmdb, chip.value)) {
			Text("TMDB", mono(500, size.sourceText, 1, .1), color = colors.ink(.45f))
			Text(chip.value, value)
		}

		is MetaChip.Critics -> ScoreChip(size, stringResource(R.string.crackflix_score_critics, chip.value)) {
			TomatoIcon((size.icon + 2).px)
			Text(chip.value, value)
		}

		is MetaChip.Label if chip.tone != ChipTone.Neutral -> TintedChip(
			chip.text,
			chip.tone,
			height = size.height,
			padding = size.padding,
			radius = size.radius,
			style = labelText,
			icon = chip.icon,
		)

		// Beside large scores it is only a note.
		is MetaChip.Label if size == MetaChipSize.Large -> ScoreChip(size, chip.text, fill = .06f, line = .09f) {
			Text(chip.text, labelText, color = colors.ink(.7f))
		}

		is MetaChip.Label -> ScoreChip(size, chip.text) { Text(chip.text, value) }

		is MetaChip.Status -> {
			val text = stringResource(chip.status.look.label)
			TintedChip(text, chip.status.tone, height = size.height, padding = size.padding, radius = size.radius, style = labelText)
		}
	}
}

@Composable
private fun ScoreChip(
	size: MetaChipSize,
	description: String,
	fill: Float = if (size == MetaChipSize.Large) .08f else .07f,
	line: Float = .1f,
	content: @Composable RowScope.() -> Unit,
) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(size.radius.px)
	val border = if (size == MetaChipSize.Large) 1 else 0
	Row(
		Modifier
			.height((size.height + border * 2).px)
			.background(colors.lift(fill), shape)
			.then(if (border > 0) Modifier.border(border.px, colors.lift(line), shape) else Modifier)
			.padding(horizontal = (size.padding + border).px)
			.clearAndSetSemantics { contentDescription = description },
		horizontalArrangement = Arrangement.spacedBy(if (size == MetaChipSize.Large) 7.px else 6.px),
		verticalAlignment = Alignment.CenterVertically,
		content = content,
	)
}

/**
 * A label on a tinted fill with a matching hairline: formats, states and section markers. The hairline adds a pixel on every side
 * to [height] and [padding].
 */
@Composable
fun TintedChip(
	text: String,
	tone: ChipTone,
	modifier: Modifier = Modifier,
	height: Int = 28,
	padding: Int = 10,
	radius: Int = 8,
	style: TextStyle = rubik(500, 11.5),
	icon: CrackflixIcon? = null,
	iconSize: Int = 13,
) {
	val tint = CrackflixTheme.colors.chip(tone)
	val shape = RoundedCornerShape(radius.px)
	Row(
		modifier
			.height((height + 2).px)
			.background(tint.fill, shape)
			.border(1.px, tint.border, shape)
			.padding(horizontal = (padding + 1).px),
		horizontalArrangement = Arrangement.spacedBy(7.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		if (icon != null) Icon(icon, iconSize.px, tint = tint.text)
		Text(text, style, color = tint.text)
	}
}

/** A small count on a solid accent fill, such as the number of active filters. */
@Composable
fun CountPill(text: String, modifier: Modifier = Modifier) {
	Box(
		modifier.height(22.px).background(CrackflixPalette.Cyan, RoundedCornerShape(7.px)).padding(horizontal = 6.px).widthIn(min = 22.px),
		contentAlignment = Alignment.Center,
	) {
		Text(text, rubik(600, 12), color = CrackflixPalette.OnCyan)
	}
}
