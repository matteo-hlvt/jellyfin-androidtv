package app.crackflix.tv.ui.detail

import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Test

class EpisodeDetailScreenTest : ScreenTest() {
	private fun show(state: EpisodeDetailState = DetailFixtures.episode) = showInShell(RailDestination.Shows, isRoot = false) {
		EpisodeDetailScreen(state, DetailActions())
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("actions:play")
		capture("19-episode-detail")
	}

	@Test
	fun regionsFollowTheSpec() {
		show()
		right(5)
		assertFocused("panel:versions")
		down()
		assertFocused("row-cast:ilse-marren")
		right(2)
		down()
		assertFocused("row-guests:javon-ellery")
		capture("19-episode-detail-guests")
		down()
		assertFocused("row-season:e9")
		capture("19-episode-detail-season")
		down()
		assertFocused("row-season:e9")
		up(2)
		assertFocused("row-cast:nour-haddad")
		up()
		assertFocused("actions:more")
	}

	@Test
	fun longTitlesAndMissingFacts() {
		val info = DetailFixtures.episode.info
		show(
			DetailFixtures.episode.copy(
				info = info.copy(
					title = "The One Where Everybody Finally Says What They Meant to Say Last Winter",
					overview = DetailFixtures.LongText,
				),
				version = DetailFixtures.episode.version?.copy(format = null, playMethod = null, others = null),
			),
		)
		capture("19-episode-detail-long")
		up()
		assertFocused("overview:text")
		right()
		assertFocused("overview:text")
		down()
		assertFocused("actions:play")
	}
}
