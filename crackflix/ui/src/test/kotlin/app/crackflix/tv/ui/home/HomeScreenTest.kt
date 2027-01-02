package app.crackflix.tv.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.Fixtures
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class HomeScreenTest : ScreenTest() {
	private var state by mutableStateOf(HomeState(rows = listOf(Fixtures.continueWatching, Fixtures.recentMovies, Fixtures.recentSeries)))
	private val selected = mutableListOf<MediaCard>()
	private val actions = HomeActions(onSelect = { _, card -> selected += card })

	private fun show() = showInShell(RailDestination.Home) { HomeScreen(state, actions) }

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("row-resume:nightjar")
		capture("03-home")
	}

	@Test
	fun rowsTakeThePlaceOfTheFirstOneAndRememberTheirCard() {
		show()
		right(2)
		assertFocused("row-resume:copper-sky")
		down()
		assertFocused("row-recent-movies:ashgrove")
		capture("03-home-row-2")
		right(4)
		down()
		capture("03-home-row-3")
		up()
		assertFocused("row-recent-movies:nine-rivers")
		up()
		assertFocused("row-resume:copper-sky")
	}

	@Test
	fun leftAtTheStartOfARowOpensTheRail() {
		show()
		up()
		left()
		assertFocused("rail:Home")
		right()
		assertFocused("row-resume:nightjar")
		right(9)
		assertFocused("row-resume:vesper-station")
		capture("03-home-row-end")
	}

	@Test
	fun backMovesToTheRailAndThenLeavesTheApp() {
		show()
		right()
		assert(back())
		assertFocused("rail:Home")
		capture("03-home-rail")
		assertFalse(back())
	}

	@Test
	fun railReturnsToTheCardFocusCameFrom() {
		show()
		right(3)
		back()
		down()
		assertFocused("rail:Movies")
		right()
		assertFocused("row-resume:field-notes")
	}

	@Test
	fun aPlayedCardStaysInViewWhenItMovesToTheFront() {
		show()
		val front = positionOf("row-resume:nightjar")
		right(3)
		assertFocused("row-resume:field-notes")
		val row = Fixtures.continueWatching
		val played = row.cards.single { it.id == "field-notes" }
		change(row.copy(cards = listOf(played) + (row.cards - played)))
		assertFocused("row-resume:field-notes")
		assertEquals(front, positionOf("row-resume:field-notes"))
		left()
		assertFocused("rail:Home")
	}

	@Test
	fun aNewCardShowsUpInARowWithoutFocus() {
		show()
		val row = Fixtures.recentMovies
		val front = positionOf("row-recent-movies:${row.cards.first().id}")
		change(row.copy(cards = listOf(Fixtures.card("Tidewater", "2026", 100)) + row.cards))
		assertEquals(front, positionOf("row-recent-movies:tidewater"))
		assertFocused("row-resume:nightjar")
	}

	/** Loads [row] again, with other cards. */
	private fun change(row: MediaRow) {
		state = state.copy(rows = state.rows.map { if (it.id == row.id) row else it })
		settle()
	}

	@Test
	fun selectReportsTheCard() {
		show()
		right()
		select()
		assertEquals(listOf("harbourlight"), selected.map { it.id })
	}
}
