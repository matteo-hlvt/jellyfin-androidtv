package app.crackflix.tv.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DetailPage
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.MetaChipSize
import app.crackflix.tv.ui.component.MetaChips
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Season
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlin.math.roundToInt

/** Everything a series page shows. */
@Immutable
data class SeriesDetailState(
	val breadcrumb: List<String>,
	val info: TitleInfo,
	val actions: List<DetailAction>,
	/** Up to four facts below the actions: creator, cast, studio and progress. */
	val facts: List<Fact> = emptyList(),
	/** Watched fraction of the whole series, 0 to 1. Null hides the bar below the poster. */
	val watched: Float? = null,
	/** Tabs in the order they are shown. */
	val seasons: List<Season> = emptyList(),
	/** The season whose episodes are shown. */
	val selectedSeason: String? = seasons.firstOrNull()?.id,
	/** Cast and related titles. */
	val rows: List<MediaRow> = emptyList(),
	/** Sheets by the id of the action or menu option that opens them. */
	val sheets: Map<String, DetailSheet> = emptyMap(),
	/** Change it to start over at the primary action, such as after playback. */
	val visit: Int = 0,
)

/** What the user can do on a series page. */
@Immutable
class SeriesDetailActions(
	val page: DetailActions = DetailActions(),
	/** Shows another season. Its episodes may still have to be loaded. */
	val onSeason: (String) -> Unit = {},
	/** Select on an episode: plays or opens it. */
	val onEpisode: (String) -> Unit = {},
	/** Long press on an episode. Always opens its page. */
	val onEpisodeDetails: (String) -> Unit = {},
	/** The button in the notice that replaces the episodes of a season. */
	val onSeasonNotice: (String) -> Unit = {},
)

/** A series in the library: what to watch next, and every season below it. */
@Composable
fun SeriesDetailScreen(state: SeriesDetailState, actions: SeriesDetailActions, modifier: Modifier = Modifier) = key(state.visit) {
	val sheet = rememberOpenSheet()
	val hero = Section(HeroSection, SeriesHeroHeight, canFocus = canFocusHero(state.actions)) {
		SeriesHero(state, state.sheets.opener(sheet, actions.page.onAction))
	}
	val seasons = Section(SeasonSection, SeasonSectionHeight) { SeasonEpisodes(state.seasons, state.selectedSeason, actions) }
	DetailPage(
		backdrop = state.info.backdrop,
		breadcrumb = state.breadcrumb,
		sections = listOfNotNull(hero, seasons.takeIf { state.seasons.isNotEmpty() }) + detailRows(state.rows, actions.page.onCard),
		modifier = modifier,
		breadcrumbTop = TitleBreadcrumbTop,
	)
	DetailSheets(state.sheets, sheet, state.info.title, actions.page)
}

/** Height of the hero on series pages: the season tabs start right below it. */
private const val SeriesHeroHeight = 656

/** Top of the breadcrumb on pages that start with a title logo at the left. */
internal const val TitleBreadcrumbTop = 104

@Composable
private fun SeriesHero(state: SeriesDetailState, onAction: (String) -> Unit) {
	val info = state.info
	// The season tabs stay where they are, so the description only gets the room that missing parts leave.
	val lines = 2 + (if (info.chips.isEmpty()) 2 else 0) + (if (state.facts.isEmpty()) 2 else 0)
	val overview = rememberReadMore(info.overview, rubik(400, 19, 1.6), width = 880, maxLines = lines)
	HeroRegions(state.actions, panelKeys = emptyList(), overview = overview.group) { actionGroup, _ ->
		Column(Modifier.padding(start = 164.px, top = 145.px).width(1100.px)) {
			TitleLogo(info, width = 472, height = 122)
			if (info.facts.isNotEmpty()) Facts(info.facts, CrackflixType.Facts, Modifier.padding(top = 20.px))
			if (info.chips.isNotEmpty()) MetaChips(info.chips, MetaChipSize.Large, Modifier.padding(top = 20.px))
			ReadMoreText(overview, info.title, Modifier.padding(top = 26.px), CrackflixTheme.colors.ink(.72f))
			ActionRow(state.actions, actionGroup, onAction, Modifier.padding(top = 34.px))
			if (state.facts.isNotEmpty()) FactGrid(state.facts, Modifier.padding(top = 38.px))
		}
		Column(Modifier.align(Alignment.TopEnd).padding(top = 120.px, end = 78.px)) {
			HeroPoster(info.poster, info.title)
			if (state.watched != null) SeriesProgress(state.watched, Modifier.padding(top = 18.px))
		}
	}
}

/** Facts in four equal columns. */
@Composable
private fun FactGrid(facts: List<Fact>, modifier: Modifier = Modifier) {
	Row(modifier.width(1000.px), Arrangement.spacedBy(34.px)) {
		repeat(4) { column ->
			Box(Modifier.weight(1f)) {
				val fact = facts.getOrNull(column) ?: return@Box
				Column(Modifier, Arrangement.spacedBy(9.px)) {
					Kicker(fact.label, size = 10.5)
					Text(fact.value, rubik(400, 16, 1.45), color = CrackflixTheme.colors.ink(.8f))
				}
			}
		}
	}
}

@Composable
private fun SeriesProgress(watched: Float, modifier: Modifier = Modifier) {
	Column(modifier.width(300.px), Arrangement.spacedBy(10.px)) {
		ProgressBar(watched, Modifier.fillMaxWidth(), height = 5)
		Text(
			stringResource(R.string.crackflix_detail_series_progress, (watched * 100).roundToInt()).uppercase(),
			mono(400, 13, 1, .06),
			color = CrackflixTheme.colors.ink(.45f),
		)
	}
}
