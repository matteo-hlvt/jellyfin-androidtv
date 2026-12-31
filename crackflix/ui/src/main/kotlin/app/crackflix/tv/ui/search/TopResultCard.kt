package app.crackflix.tv.ui.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.CardBadges
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.MetaChipSize
import app.crackflix.tv.ui.component.MetaChips
import app.crackflix.tv.ui.component.PlaceholderCard
import app.crackflix.tv.ui.component.ProgressStrip
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.detail.ActionRow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Height of the card with the best match, including its hairline. */
internal const val TopResultHeight = 332

/** The best match with everything needed to decide about it, and the buttons to act on it. */
@Composable
internal fun TopResultCard(top: TopResult, group: FocusGroup, modifier: Modifier = Modifier, onAction: (String) -> Unit) {
	val colors = CrackflixTheme.colors
	TopResultFrame(modifier, poster = { TopResultPoster(top.card) }) {
		Text(top.card.title, rubik(600, 40, 1.1, -.02), maxLines = 2)
		if (top.facts.isNotEmpty()) {
			Facts(top.facts, rubik(400, 17), Modifier.padding(top = 14.px), color = colors.ink(.6f), gap = 12.px)
		}
		if (top.chips.isNotEmpty()) MetaChips(top.chips, MetaChipSize.Small, Modifier.padding(top = 16.px))
		// The description takes the lines that are left between a long title and the buttons.
		Box(Modifier.weight(1f).padding(top = 18.px, bottom = 12.px)) {
			if (top.overview != null) {
				Text(top.overview, rubik(400, 17, 1.55), Modifier.widthIn(max = 620.px), color = colors.ink(.62f), maxLines = 3)
			}
		}
		ActionRow(top.actions, group, onAction, size = ButtonSize.Compact)
	}
}

/** Keys for the focus group of the buttons on the card. */
internal fun TopResult.focusKeys(): List<String?> = actions.map { action ->
	action.id.takeIf { action.enabled && (action.style != DetailAction.Style.Icon || action.icon != null) }
}

@Composable
private fun TopResultPoster(card: MediaCard) {
	val metrics = Cards.Poster
	Box(Modifier.size(metrics.width.px, metrics.artHeight.px).clip(RoundedCornerShape(metrics.radius.px))) {
		Artwork(card.art, Modifier.fillMaxSize(), tag = metrics.tag, title = card.title, titleAlpha = 1f)
		CardBadges(card, metrics)
		ProgressStrip(card.progress, metrics.progressHeight.px, Modifier.align(Alignment.BottomStart))
	}
}

/** Stands in for the card while the first results are on their way. */
@Composable
internal fun TopResultPlaceholder(modifier: Modifier = Modifier) = TopResultFrame(
	modifier,
	poster = { PlaceholderCard(Cards.Poster, Modifier.height(Cards.Poster.artHeight.px)) },
) {
	PlaceholderBar(width = 380, height = 34, top = 4)
	PlaceholderBar(width = 300, height = 16, top = 22)
	PlaceholderBar(width = 440, height = 30, top = 18)
	PlaceholderBar(width = 620, height = 14, top = 24)
	PlaceholderBar(width = 480, height = 14, top = 12)
	Spacer(Modifier.weight(1f))
	Row(horizontalArrangement = Arrangement.spacedBy(10.px)) {
		PlaceholderBar(width = 108, height = 54, radius = 13)
		PlaceholderBar(width = 126, height = 54, radius = 13)
	}
}

@Composable
private fun PlaceholderBar(width: Int, height: Int, top: Int = 0, radius: Int = 8) = Box(
	Modifier.padding(top = top.px).size(width.px, height.px).background(CrackflixTheme.colors.lift(.05f), RoundedCornerShape(radius.px)),
)

@Composable
private fun TopResultFrame(
	modifier: Modifier,
	poster: @Composable () -> Unit,
	content: @Composable ColumnScope.() -> Unit,
) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(20.px)
	Row(
		modifier
			.fillMaxWidth()
			.height(TopResultHeight.px)
			.background(colors.lift(.055f), shape)
			.border(1.px, colors.lift(.1f), shape)
			.padding(19.px),
	) {
		poster()
		Spacer(Modifier.width(26.px))
		Column(Modifier.weight(1f).fillMaxHeight().padding(top = 8.px, end = 4.px, bottom = 4.px), content = content)
	}
}
