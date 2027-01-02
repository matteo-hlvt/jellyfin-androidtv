package app.crackflix.tv.ui.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.component.CardMetrics
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.DetailPage
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.MetaChipSize
import app.crackflix.tv.ui.component.MetaChips
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.gap
import app.crackflix.tv.ui.image.ArtTint
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.model.VersionInfo
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything an episode page shows. */
@Immutable
data class EpisodeDetailState(
	val breadcrumb: List<String>,
	/** Name of the series, shown above the title while there is no [logo][TitleInfo.logo]. */
	val series: String,
	/** The episode itself, with the logo of its series. There is no poster on this page. */
	val info: TitleInfo,
	val actions: List<DetailAction>,
	val version: VersionInfo? = null,
	/** Cast, guest stars and the rest of the season. */
	val rows: List<MediaRow> = emptyList(),
	/** Sheets by the id of the action or menu option that opens them. [VersionsSheet] belongs to the button in the version panel. */
	val sheets: Map<String, DetailSheet> = emptyMap(),
	/** Change it to start over at the primary action, such as after playback. */
	val visit: Int = 0,
)

/** An episode in the library. */
@Composable
fun EpisodeDetailScreen(state: EpisodeDetailState, actions: DetailActions, modifier: Modifier = Modifier) = key(state.visit) {
	val sheet = rememberOpenSheet()
	val hero = Section(HeroSection, EpisodeHeroHeight, canFocus = canFocusHero(state.actions, state.version.panelKeys)) {
		EpisodeHero(state, state.sheets.opener(sheet, actions.onAction))
	}
	DetailPage(
		backdrop = state.info.backdrop,
		breadcrumb = state.breadcrumb,
		sections = listOf(hero) + detailRows(
			state.rows,
			actions.onCard,
			spacing = 33,
			metrics = { if (it == RowStyle.Cast) EpisodeCast else Cards.of(it) },
			gap = { if (it == RowStyle.Cast) EpisodeCastGap else it.gap },
			titleGap = 16,
		),
		modifier = modifier,
		breadcrumbTop = TitleBreadcrumbTop,
	)
	DetailSheets(state.sheets, sheet, state.info.title, actions)
}

/** Height of the hero on episode pages. */
internal const val EpisodeHeroHeight = 657

/** Cast circles on episode pages, which are a little smaller so two rows fit below the hero. */
internal val EpisodeCast = CardMetrics(
	130, 130, 65, 54, 11, 4, rubik(500, 16, 1.3), rubik(400, 14, 1.3), tag = "1:1", tint = ArtTint.Cast, circle = 130,
)

internal const val EpisodeCastGap = 28

@Composable
private fun EpisodeHero(state: EpisodeDetailState, onAction: (String) -> Unit) {
	val info = state.info
	val isLongTitle = rememberLineCount(info.title, CrackflixType.Display, TitleWidth) > 1
	val overview = rememberReadMore(info.overview, rubik(400, 19, 1.6), width = 800, maxLines = if (isLongTitle) 2 else 3)
	HeroRegions(state.actions, state.version.panelKeys, overview = overview.group) { actionGroup, panelGroup ->
		Column(Modifier.padding(start = 164.px, top = 150.px).width(TitleWidth.px)) {
			Box(Modifier.height(86.px), contentAlignment = Alignment.BottomStart) {
				LogoArtwork(info.logo, Modifier.size(302.px, 86.px), Alignment.BottomStart, state.series) {
					Text(state.series, rubik(600, 30, 1.1, -.01), color = CrackflixTheme.colors.ink(.72f))
				}
			}
			Text(
				info.title,
				if (isLongTitle) rubik(700, 42, 1.1, -.02) else CrackflixType.Display,
				Modifier.padding(top = 20.px).semantics { heading() },
				maxLines = 2,
			)
			if (info.facts.isNotEmpty()) Facts(info.facts, CrackflixType.Facts, Modifier.padding(top = 18.px))
			if (info.chips.isNotEmpty()) MetaChips(info.chips, MetaChipSize.Large, Modifier.padding(top = 20.px))
			ReadMoreText(overview, info.title, Modifier.padding(top = 24.px), CrackflixTheme.colors.ink(.72f))
			ActionRow(state.actions, actionGroup, onAction, Modifier.padding(top = 30.px))
		}
		if (state.version != null) {
			VersionPanel(
				state.version,
				panelGroup,
				{ onAction(VersionsSheet) },
				Modifier.align(Alignment.TopEnd).padding(end = 80.px, top = 150.px),
			)
		}
	}
}

/** Titles end before the version panel. */
private const val TitleWidth = 1180
