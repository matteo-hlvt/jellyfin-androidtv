package app.crackflix.tv.ui.seerr.browse

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Test

class SeerrPersonScreenTest : ScreenTest() {
	private var state by mutableStateOf(SeerrFixtures.person)
	private val opened = mutableListOf<String>()
	private var retries = 0

	private fun show(initial: SeerrPersonState = SeerrFixtures.person) {
		state = initial
		val actions = BrowseActions(onOpen = { opened += it.id }, onRetry = { retries++ })
		showInShell(RailDestination.Seerr, isRoot = false) { SeerrPersonScreen(state, actions) }
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("content:salt-iron")
		capture("31-seerr-person")
	}

	@Test
	fun theRailReturnsToTheGridAndTheToolbar() {
		show()
		left()
		assertFocused("rail:Seerr")
		right()
		assertFocused("content:salt-iron")
		right(8)
		assertFocused("content:northbound")
		up()
		assertFocused("toolbar:filter")
		left()
		assertFocused("toolbar:sort")
		left()
		assertFocused("rail:Seerr")
		right()
		assertFocused("toolbar:sort")
		up()
		assertFocused("toolbar:sort")
		select()
		assertFocused("list:popularity")
		back()
		assertFocused("toolbar:sort")
		down()
		assertFocused("content:northbound")
		select()
		assertEquals(listOf("northbound"), opened)
	}

	@Test
	fun headerFoldsAwayBelowTheSecondRow() {
		show()
		down()
		capture("31-seerr-person-row-2")
		down()
		assertFocused("content:syriana-line")
		capture("31-seerr-person-scrolled")
		back()
		assertFocused("content:syriana-line")
		capture("31-seerr-person-restored")
	}

	@Test
	fun littleKnownPersonWithALongName() {
		show(
			SeerrFixtures.person.copy(
				name = "Alexandrina Montgomery-Featherstonehaugh",
				portrait = Art(url = null, seed = "Alexandrina"),
				summary = listOf("Actor"),
				facts = SeerrFixtures.person.facts.take(2),
				biography = List(3) { SeerrFixtures.person.biography }.joinToString(" "),
				credits = BrowseListing(SeerrFixtures.items(SeerrFixtures.requests.take(1))),
			),
		)
		assertFocused("content:salt-iron")
		capture("31-seerr-person-long-name")
	}

	@Test
	fun creditsCanBeMissing() {
		show(SeerrPersonState(listOf("Discover", "Ilse Marren"), "Ilse Marren"))
		capture("31-seerr-person-loading")
		left()
		assertFocused("rail:Seerr")
		compose.runOnUiThread { state = SeerrFixtures.person.copy(credits = BrowseListing(BrowseContent.Offline)) }
		settle()
		right()
		assertFocused("content:action")
		capture("31-seerr-person-offline")
		select()
		assertEquals(1, retries)
		compose.runOnUiThread { state = SeerrFixtures.person.copy(credits = BrowseListing(SeerrFixtures.items(emptyList()))) }
		settle()
		capture("31-seerr-person-empty")
		assertFocused("content:action")
		select()
		assertEquals(2, retries)
	}
}
