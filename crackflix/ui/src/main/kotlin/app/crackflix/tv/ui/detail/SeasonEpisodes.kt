package app.crackflix.tv.ui.detail

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.crackflix.tv.ui.component.LocalPageGroup
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.model.Season
import app.crackflix.tv.ui.theme.px

/** Id of the section with the season tabs and the episodes below them. */
internal const val SeasonSection = "season"

/** Tabs, episodes and as much space below them as fits on the screen, so the page only scrolls for the rows that follow. */
internal const val SeasonSectionHeight = 370

/** Whether there is something to focus below the tabs. */
private val Season.canEnter: Boolean get() = if (notice != null) notice.action != null else !episodes.isNullOrEmpty()

private val Season.isLoading: Boolean get() = notice == null && episodes == null

/**
 * The season tabs with the episodes of the selected season.
 *
 * Moving along the tabs does not switch seasons; select does and keeps focus on the tab, Down does and goes on to the episodes.
 * Every season remembers its own episode. BACK steps from the episodes to the tabs and from there to the actions.
 */
@Composable
internal fun SeasonEpisodes(seasons: List<Season>, selected: String?, actions: SeriesDetailActions) {
	val page = LocalPageGroup.current
	val season = seasons.firstOrNull { it.id == selected } ?: seasons.first()
	val section = rememberFocusGroup(
		"season-section",
		listOf("tabs", "episodes".takeIf { season.canEnter }),
		// Memory only applies when focus returns to the page. Otherwise it enters on the side it comes from.
		homeKey = when (page.focusedKey) {
			null, SeasonSection -> null
			HeroSection -> "tabs"
			else -> "episodes"
		},
		owner = null,
	)
	val tabs = rememberFocusGroup("seasons", seasons.map { it.id }, homeKey = season.id, owner = null)
	// The season whose episodes should get focus as soon as they are there. Moving on to another tab cancels it.
	var entering by remember { mutableStateOf<String?>(null) }

	LaunchedEffect(tabs.focusedKey) { if (tabs.focusedKey != entering) entering = null }
	LaunchedEffect(entering, season.id, season.canEnter) {
		if (entering == season.id && season.canEnter) {
			entering = null
			section.focus("episodes")
		}
	}
	BackHandler(enabled = section.hasFocus) {
		if (section.focusedKey == "episodes") section.focus("tabs") else page.focus(HeroSection)
	}

	Column(Modifier.focusItem(page, SeasonSection, section).focusGroup(section, FocusLayout.Column)) {
		SeasonBar(seasons, season, tabs, actions.onSeason, Modifier.focusItem(section, "tabs", tabs)) { move ->
			val tab = tabs.focusedKey
			if (move != Move.Down || tab == null || (tab == season.id && !season.isLoading)) return@SeasonBar false
			entering = tab
			if (tab != season.id) actions.onSeason(tab)
			true
		}
		val memory = rememberSaveableStateHolder()
		memory.SaveableStateProvider(season.id) {
			SeasonContent(season, section, actions, Modifier.padding(top = 22.px))
		}
	}
}

@Composable
private fun SeasonContent(season: Season, section: FocusGroup, actions: SeriesDetailActions, modifier: Modifier) {
	when {
		season.notice != null -> SeasonNotice(season.notice, section, { actions.onSeasonNotice(season.id) }, modifier)
		season.episodes == null -> EpisodePlaceholders(modifier)
		season.episodes.isEmpty() -> SeasonNotice(emptySeason(), section, {}, modifier)
		else -> EpisodeStrip(season.episodes, season.nextEpisode, section, actions, modifier)
	}
}
