package app.crackflix.tv.ui.detail

import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import org.junit.Test

class PersonDetailScreenTest : ScreenTest() {
	private fun show(state: PersonDetailState = DetailFixtures.person, appearance: CrackflixAppearance = CrackflixAppearance()) =
		showInShell(RailDestination.Shows, isRoot = false, appearance = appearance) { PersonDetailScreen(state, DetailActions()) }

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("row-movies:northbound")
		capture("20-person-detail")
	}

	@Test
	fun actionsSitAboveTheRows() {
		show()
		right(2)
		up()
		assertFocused("actions:favorite")
		up()
		left()
		assertFocused("rail:Shows")
		right()
		assertFocused("actions:favorite")
		down()
		assertFocused("row-movies:salt-iron")
		down()
		assertFocused("row-discover:the-salt-road")
		capture("20-person-detail-discover")
	}

	@Test
	fun longBiographyWithoutTitles() {
		show(DetailFixtures.person.copy(biography = DetailFixtures.LongText, portrait = null, rows = emptyList()))
		assertFocused("actions:favorite")
		capture("20-person-detail-no-titles")
		up()
		assertFocused("overview:text")
		capture("20-person-detail-biography")
		select()
		assertFocused("text:text")
		down()
		capture("detail-read-more")
		back()
		assertFocused("overview:text")
	}

	@Test
	fun worksInTheLightTheme() {
		show(DetailFixtures.person.copy(facts = emptyList()), CrackflixAppearance(light = true))
		capture("20-person-detail-light")
	}
}
