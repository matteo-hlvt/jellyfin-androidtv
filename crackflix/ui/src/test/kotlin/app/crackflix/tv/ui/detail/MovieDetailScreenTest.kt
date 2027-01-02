package app.crackflix.tv.ui.detail

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MovieDetailScreenTest : ScreenTest() {
	private val pressed = mutableListOf<String>()
	private val sheets = mutableListOf<String>()

	private fun show(state: MovieDetailState = DetailFixtures.movie) = showInShell(RailDestination.Movies, isRoot = false) {
		MovieDetailScreen(
			state,
			DetailActions(
				onAction = { pressed += it },
				onVersion = { pressed += "version $it" },
				onTrailer = { pressed += "trailer $it" },
				onPlaylist = { pressed += "playlist $it" },
				onCreatePlaylist = { pressed += "create $it" },
				onCard = { row, card -> pressed += "${row.id}:${card.id}" },
				onSheet = { sheets += it },
			),
		)
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("actions:play")
		capture("17-movie-detail")
	}

	@Test
	fun actionsLeadToTheVersionPanelAndBack() {
		show()
		left()
		assertFocused("rail:Movies")
		right()
		up()
		assertFocused("actions:play")
		right(6)
		assertFocused("panel:versions")
		capture("17-movie-detail-versions")
		right()
		up()
		assertFocused("panel:versions")
		select()
		assertFocused("list:remux")
		capture("detail-versions")
		down()
		select()
		assertEquals(listOf("version web"), pressed)
		assertFocused("panel:versions")
		left()
		assertFocused("actions:more")
	}

	@Test
	fun rowsScrollThePageAndRestoreTheirCard() {
		show()
		down()
		assertFocused("row-cast:ilse-marren")
		capture("17-movie-detail-cast")
		right(5)
		assertFocused("row-cast:kai-bergstr-m")
		down()
		assertFocused("row-similar:ashgrove")
		capture("17-movie-detail-similar")
		up()
		assertFocused("row-cast:kai-bergstr-m")
		up()
		assertFocused("actions:play")
		capture("17-movie-detail-returned")
	}

	@Test
	fun menuOptionsActOrOpenAnotherSheet() {
		show()
		right(5)
		select()
		assertFocused("list:shuffle")
		capture("detail-more")
		select()
		assertFocused("actions:more")
		select()
		down(3)
		select()
		// Focus starts on the way out of anything destructive.
		assertFocused("buttons:cancel")
		capture("detail-confirm")
		back()
		assertFocused("actions:more")
		select()
		down(3)
		select()
		right()
		select()
		assertEquals(listOf("shuffle", "delete"), pressed)
	}

	@OptIn(ExperimentalTestApi::class)
	@Test
	fun selectThatIsHeldOrPressedTwiceDoesNotConfirmADeletion() {
		show()
		right(5)
		select()
		down(3)
		compose.onRoot().performKeyInput {
			keyDown(Key.DirectionCenter)
			advanceEventTime(2_000)
			keyUp(Key.DirectionCenter)
		}
		settle()
		assertFocused("buttons:cancel")
		back()

		select()
		down(3)
		repeat(2) {
			compose.onRoot().performKeyInput {
				keyDown(Key.DirectionCenter)
				keyUp(Key.DirectionCenter)
			}
		}
		settle()
		assertFocused("actions:more")
		assertTrue("$pressed", pressed.isEmpty())
	}

	@Test
	fun trailersAndSingleActions() {
		show()
		right()
		select()
		assertFocused("list:t1")
		capture("detail-trailers")
		down()
		select()
		right()
		select()
		assertEquals(listOf("trailer t2", "watched"), pressed)
	}

	@Test
	fun addsToAnExistingOrNewPlaylist() {
		show()
		right(4)
		select()
		assertFocused("list:crackflix:new")
		capture("detail-playlist")
		down()
		select()
		select()
		select()
		assertFocused("name:field")
		capture("detail-playlist-name")
		compose.onNodeWithTag("name:field").performTextInput(" Rainy days ")
		settle()
		down()
		assertFocused("buttons:create")
		capture("detail-playlist-name-filled")
		up()
		left()
		assertFocused("name:field")
		down()
		select()
		assertFocused("actions:list")
		assertEquals(listOf("playlist friday", "create Rainy days"), pressed)
		assertEquals("each time the sheet opened", listOf("list", "list"), sheets)
	}

	@Test
	fun theNameOfAPlaylistIsRequired() {
		show(DetailFixtures.movie.copy(sheets = mapOf("list" to DetailSheet.Playlists(playlists = null))))
		right(4)
		select()
		capture("detail-playlist-loading")
		down()
		assertFocused("list:crackflix:new")
		select()
		down()
		assertFocused("buttons:cancel")
		select()
		assertFocused("list:crackflix:new")
		back()
		assertFocused("actions:list")
	}

	@Test
	fun aLongOverviewOpensInFull() {
		show(DetailFixtures.movie.copy(info = DetailFixtures.movie.info.copy(overview = DetailFixtures.LongText)))
		up()
		assertFocused("overview:text")
		capture("17-movie-detail-overview")
		right()
		assertFocused("panel:versions")
		up()
		left()
		assertFocused("actions:play")
		up()
		select()
		select()
		assertFocused("overview:text")
		down()
		assertFocused("actions:play")
	}
}
