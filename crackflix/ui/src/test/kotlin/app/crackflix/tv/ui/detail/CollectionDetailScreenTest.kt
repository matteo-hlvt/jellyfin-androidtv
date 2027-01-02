package app.crackflix.tv.ui.detail

import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Test

class CollectionDetailScreenTest : ScreenTest() {
	@Test
	fun showsItsTitlesBelowTheHero() {
		showInShell(RailDestination.Movies, isRoot = false) { CollectionDetailScreen(DetailFixtures.collection, DetailActions()) }
		assertFocused("actions:play")
		capture("collection-detail")
		right(4)
		assertFocused("actions:more")
		down()
		assertFocused("row-items:ashgrove")
		down()
		assertFocused("row-items:ashgrove")
	}
}
