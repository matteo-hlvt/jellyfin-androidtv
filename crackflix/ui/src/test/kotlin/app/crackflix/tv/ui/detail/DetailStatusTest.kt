package app.crackflix.tv.ui.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Test

class DetailStatusTest : ScreenTest() {
	private val events = mutableListOf<String>()

	@Test
	fun placeholdersMakeWayForThePage() {
		var layout by mutableStateOf<DetailLayout?>(DetailLayout.Movie)
		showInShell(RailDestination.Shows, isRoot = false) {
			val current = layout
			if (current == null) SeriesDetailScreen(DetailFixtures.series, SeriesDetailActions())
			else DetailLoadingScreen(current, listOf("Library", "Nightjar"))
		}
		DetailLayout.entries.forEach {
			layout = it
			settle()
			down()
			capture("detail-loading-${it.name.lowercase()}")
		}
		layout = null
		settle()
		assertFocused("actions:play")
	}

	@Test
	fun problemsOfferAWayOn() {
		var problem by mutableStateOf(DetailProblem.Failed)
		showInShell(RailDestination.Movies, isRoot = false) {
			DetailProblemScreen(problem, listOf("Movies", "Salt & Iron"), { events += "retry" }, { events += "sign in" }, { events += "back" })
		}
		DetailProblem.entries.forEach {
			problem = it
			settle()
			assertFocused("content:action")
			select()
			capture("detail-problem-${it.name.lowercase()}")
		}
		assertEquals(listOf("retry", "retry", "sign in", "back"), events)
	}
}
