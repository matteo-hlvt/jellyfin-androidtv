package app.crackflix.tv.ui.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.model.EpisodeCard
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.model.Season
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SeriesDetailScreenTest : ScreenTest() {
	private val events = mutableListOf<String>()
	private var state by mutableStateOf(DetailFixtures.series)

	private fun show(initial: SeriesDetailState = DetailFixtures.series, direction: LayoutDirection = LayoutDirection.Ltr) {
		state = initial
		showInShell(RailDestination.Shows, isRoot = false, direction = direction) {
			SeriesDetailScreen(
				state,
				SeriesDetailActions(
					onSeason = {
						events += "season $it"
						state = state.copy(selectedSeason = it)
					},
					onEpisode = { events += "play $it" },
					onEpisodeDetails = { events += "open $it" },
					onSeasonNotice = { events += "retry $it" },
				),
			)
		}
	}

	/** Finishes loading the season [id]. */
	private fun load(id: String, change: (Season) -> Season) {
		state = state.copy(seasons = state.seasons.map { if (it.id == id) change(it) else it })
		settle()
	}

	@OptIn(ExperimentalTestApi::class)
	private fun longPress(key: Key) {
		compose.onRoot().performKeyInput {
			keyDown(key)
			advanceEventTime(1_000)
			keyUp(key)
		}
		settle()
	}

	private fun longSeason(count: Int) = List(count) { index ->
		val number = index + 1
		EpisodeCard("long-$number", "Chapter $number", "E$number", "45m", "What happened on day $number.", playable = true)
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("actions:play")
		capture("18-series-detail")
	}

	@Test
	fun regionsStepDownAndBackStepsUp() {
		show()
		left()
		assertFocused("rail:Shows")
		right()
		up()
		assertFocused("actions:play")
		right(6)
		assertFocused("actions:more")
		down()
		assertFocused("seasons:s4")
		capture("18-series-detail-tabs")
		left()
		assertFocused("rail:Shows")
		right()
		assertFocused("seasons:s4")
		down()
		assertFocused("episodes:e9")
		left()
		assertFocused("rail:Shows")
		right()
		assertFocused("episodes:e9")
		right(2)
		assertFocused("episodes:e8")
		capture("18-series-detail-episodes")
		select()
		longPress(Key.DirectionCenter)
		assertEquals(listOf("play e8", "open e8"), events)
		down()
		assertFocused("row-cast:ilse-marren")
		capture("18-series-detail-cast")
		up()
		assertFocused("episodes:e8")
		assertTrue(back())
		assertFocused("seasons:s4")
		assertTrue(back())
		assertFocused("actions:more")
		assertFalse("BACK from the actions leaves the page", back())
	}

	@Test
	fun seasonsLoadWhileFocusStaysOnTheTab() {
		show()
		down()
		right()
		assertFocused("seasons:s3")
		assertEquals(emptyList<String>(), events)
		select()
		assertFocused("seasons:s3")
		capture("18-series-detail-season-loading")
		// Pressing Down early waits for the episodes instead of skipping them.
		down()
		assertFocused("seasons:s3")
		load("s3") { it.copy(episodes = longSeason(24), episodeCount = 24, nextEpisode = "long-9") }
		assertFocused("episodes:long-9")
		capture("18-series-detail-season-next")
		right()
		up()
		assertFocused("seasons:s3")
		left()
		down()
		assertEquals(listOf("season s3", "season s4"), events)
		assertFocused("episodes:e9")
		up()
		right()
		down()
		assertFocused("episodes:long-10")
	}

	@Test
	fun seasonProblemsKeepThePageUsable() {
		show()
		down()
		right()
		select()
		load("s3") { it.copy(notice = Notice(NoticeKind.Error, "Couldn't load season 3", "The server didn't answer.", "Try again")) }
		down()
		assertFocused("episodes:action")
		capture("18-series-detail-season-failed")
		select()
		assertEquals(listOf("season s3", "retry s3"), events)
		down()
		up()
		assertFocused("episodes:action")
		up()
		load("s3") { it.copy(notice = null, episodes = emptyList(), episodeCount = 0) }
		capture("18-series-detail-season-empty")
		down()
		assertFocused("row-cast:ilse-marren")
		up()
		assertFocused("seasons:s3")
	}

	@Test
	fun manySeasonsAndUpcomingEpisodesAndLongText() {
		val upcoming = DetailFixtures.episodes.mapIndexed { index, episode ->
			if (index == 0) return@mapIndexed episode
			episode.copy(unavailable = true, playable = false, watched = false, progress = null, detail = "6 Aug 2026")
		}
		show(
			DetailFixtures.series.copy(
				info = DetailFixtures.series.info.copy(
					title = "The Extraordinarily Long Story of the Harbour Town at the End of the World",
					overview = DetailFixtures.LongText,
				),
				seasons = List(24) { Season("s${24 - it}", "Season ${24 - it}", upcoming, episodeCount = 1) },
				selectedSeason = "s10",
			),
		)
		capture("18-series-detail-long")
		up()
		assertFocused("overview:text")
		down(2)
		assertFocused("seasons:s10")
		right(9)
		assertFocused("seasons:s1")
		capture("18-series-detail-many-seasons")
	}

	@Test
	fun aSparseSeriesHasNoHoles() {
		val info = DetailFixtures.series.info
		show(
			DetailFixtures.series.copy(
				info = info.copy(poster = null, backdrop = null, chips = emptyList(), overview = DetailFixtures.LongText),
				facts = emptyList(),
				watched = null,
				seasons = listOf(Season("s1", "Season 1", DetailFixtures.episodes.take(1))),
				rows = emptyList(),
			),
		)
		capture("18-series-detail-sparse")
		down(2)
		assertFocused("episodes:e9")
		down()
		right()
		assertFocused("episodes:e9")
	}

	@Test
	fun aSeasonOpensAtTheNextEpisode() {
		show()
		down()
		right()
		select()
		load("s3") { it.copy(episodes = longSeason(24), episodeCount = 24, nextEpisode = "long-9") }
		val before = positionOf("episodes:long-9").x
		down()
		assertFocused("episodes:long-9")
		// The focused card is a little larger.
		assertEquals(before, positionOf("episodes:long-9").x, 10f)
	}

	@Test
	fun startsOverAfterPlayback() {
		show()
		down(2)
		right(2)
		assertFocused("episodes:e8")
		state = state.copy(visit = 1)
		settle()
		assertFocused("actions:play")
	}

	@Test
	fun mirrorsInRightToLeftLayouts() {
		show(direction = LayoutDirection.Rtl)
		down()
		left()
		assertFocused("seasons:s3")
		capture("18-series-detail-rtl")
	}
}
