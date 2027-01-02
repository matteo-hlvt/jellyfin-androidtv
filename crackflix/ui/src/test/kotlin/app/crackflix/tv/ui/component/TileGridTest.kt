package app.crackflix.tv.ui.component

import androidx.compose.runtime.Composable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.testing.ScreenTest
import org.junit.Test

class TileGridTest : ScreenTest() {
	private fun tiles(names: List<String>, halves: Int) = names.mapIndexed { index, name ->
		TileCard(name.lowercase(), name, "${120 - index * 3} items", List(halves) { Art(seed = name, hue = (14 + index * 37 + it * 150) % 360) })
	}

	private fun show(tiles: List<TileCard>, style: TileStyle, placement: GridPlacement) = showInShell(RailDestination.Movies) {
		BrowsePage(
			title = PageTitle("Movies", "${tiles.size} genres"),
			tabs = listOf(Tab("library", "Library"), Tab("genres", "Genres"), Tab("studios", "Studios")),
			selectedTab = "genres",
			hasPill = false,
		) { scope ->
			val group = rememberTileGroup(tiles)
			FocusGrid(tiles.size, { tiles[it].id }, group, placement, onExit = scope::leave) { index ->
				TileCardItem(tiles[index], style, group) {}
			}
		}
	}

	@Composable
	private fun rememberTileGroup(tiles: List<TileCard>) = rememberFocusGroup("content", tiles.map { it.id })

	private val genres = listOf(
		"Action", "Adventure", "Animation", "Comedy", "Crime", "Documentary", "Drama", "Family", "Fantasy", "History", "Horror", "Music",
		"Mystery", "Romance", "Science Fiction", "Thriller", "War", "Western",
	)

	@Test
	fun genres() {
		show(tiles(genres, 2), TileStyle.Genre, GridPlacement.Genres)
		assertFocused("content:action")
		capture("component-genres")
		right(4)
		down(3)
		assertFocused("content:western")
		capture("component-genres-end")
	}

	@Test
	fun studios() {
		show(tiles(genres, 1), TileStyle.Studio, GridPlacement.Studios)
		assertFocused("content:action")
		capture("component-studios")
	}
}
