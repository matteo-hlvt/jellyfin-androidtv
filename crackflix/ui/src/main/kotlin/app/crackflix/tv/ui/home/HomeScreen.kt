package app.crackflix.tv.ui.home

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.AmbientLight
import app.crackflix.tv.ui.component.Backdrop
import app.crackflix.tv.ui.component.BackdropStyle
import app.crackflix.tv.ui.component.BottomFade
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.MetaChipSize
import app.crackflix.tv.ui.component.MetaChips
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.RowPlacement
import app.crackflix.tv.ui.component.RowStack
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.gap
import app.crackflix.tv.ui.component.rememberReflection
import app.crackflix.tv.ui.component.rememberRowStackGroup
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything Home shows. */
@Immutable
data class HomeState(
	val rows: List<MediaRow> = emptyList(),
	/** Complete details of the focused card, once they have loaded. Until then the hero shows the card's own reflection. */
	val details: Reflection? = null,
	/** Replaces the rows when there is nothing to show. */
	val notice: Notice? = null,
)

/** What the user can do on Home. */
@Immutable
class HomeActions(
	/** Focus moved to a card. Use it to load the details the hero shows. */
	val onFocus: (MediaCard) -> Unit = {},
	/** Select on a card: plays what is playable and opens the details of everything else. */
	val onSelect: (MediaRow, MediaCard) -> Unit = { _, _ -> },
	/** Long press on a card. Always opens the details. */
	val onDetails: (MediaRow, MediaCard) -> Unit = { _, _ -> },
	val onNotice: () -> Unit = {},
)

/** Home: a hero that describes the focused card above rows that scroll into its place. */
@Composable
fun HomeScreen(state: HomeState, actions: HomeActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus("content")
	var focused by remember { mutableStateOf<MediaCard?>(null) }
	val card = focused ?: state.rows.firstNotNullOfOrNull { it.cards.firstOrNull() }
	val reflection = rememberReflection(state.details?.takeIf { it.id == card?.id } ?: card?.reflection)

	FocusScreen(focus, modifier) {
		Crossfade(
			targetState = reflection?.backdrop,
			animationSpec = if (CrackflixTheme.appearance.reduceMotion) snap() else tween(320),
			label = "backdrop",
		) { Backdrop(it, BackdropStyle.Home) }
		AmbientLight(Ambient.Rail, art = reflection?.backdrop)

		if (state.notice != null) {
			NoticePanel(state.notice, Modifier.padding(start = 100.px), onAction = actions.onNotice)
		} else {
			Hero(reflection, Modifier.padding(start = 164.px, top = 48.px))
			val group = rememberRowStackGroup(state.rows)
			RowStack(
				rows = state.rows,
				group = group,
				placement = RowPlacement.Home,
				top = 508,
				clipTop = 488,
				spacing = { 42 },
				gap = { if (it == RowStyle.Landscape) 26 else it.gap },
				onFocus = { _, card ->
					focused = card
					actions.onFocus(card)
				},
				onLongPress = actions.onDetails,
				onPress = actions.onSelect,
			)
		}
		BottomFade()
	}
}

/** Details of the focused card. It is not a control: focus never enters it. */
@Composable
private fun Hero(reflection: Reflection?, modifier: Modifier = Modifier) {
	if (reflection == null) return
	val colors = CrackflixTheme.colors
	Column(modifier.width(879.px).fillMaxSize()) {
		// Badge and title keep their space, so the facts below do not jump while focus moves between items.
		Box(Modifier.height(58.px)) {
			if (reflection.badge != null) {
				TintedChip(reflection.badge.uppercase(), ChipTone.Cyan, height = 30, padding = 12, style = mono(500, 12, 1, .12))
			}
		}
		Box(Modifier.height(134.px), contentAlignment = Alignment.BottomStart) {
			LogoArtwork(reflection.logo, Modifier.size(520.px, 134.px), Alignment.BottomStart, reflection.title) {
				Text(reflection.title, CrackflixType.Display, Modifier.widthIn(max = 860.px), maxLines = 2)
			}
		}
		if (reflection.facts.isNotEmpty()) Facts(reflection.facts, CrackflixType.Facts, Modifier.padding(top = 22.px))
		MetaChips(reflection.chips, MetaChipSize.Large, Modifier.padding(top = 20.px))
		if (reflection.overview != null) {
			Text(
				reflection.overview,
				rubik(400, 20, 1.6),
				Modifier.padding(top = 24.px).widthIn(max = 790.px),
				color = colors.ink(.74f),
				maxLines = 3,
			)
		}
	}
}
