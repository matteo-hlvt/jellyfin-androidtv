@file:UseSerializers(UUIDSerializer::class)

package app.crackflix.tv.navigation

import app.crackflix.tv.ui.browse.LibraryTab
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.shell.RailDestination
import kotlinx.serialization.Serializable
import kotlinx.serialization.UseSerializers
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.serializer.UUIDSerializer
import java.util.UUID

/** A page of the app with everything it needs to load itself, so it can be saved and restored. */
@Serializable
sealed interface Route {
	/** A page the rail opens. BACK on it leads to the rail instead of the page before it. */
	@Serializable
	sealed interface Root : Route {
		val destination: RailDestination
	}

	@Serializable
	data object Home : Root {
		override val destination get() = RailDestination.Home
	}

	/** @property query fills the search field, for searches that start outside the app. */
	@Serializable
	data class Search(val query: String = "") : Root {
		override val destination get() = RailDestination.Search
	}

	/** @property tab the tab to start on, if not the first. */
	@Serializable
	data class Movies(val tab: LibraryTab? = null) : Root {
		override val destination get() = RailDestination.Movies
	}

	/** @property tab the tab to start on, if not the first. */
	@Serializable
	data class Shows(val tab: LibraryTab? = null) : Root {
		override val destination get() = RailDestination.Shows
	}

	/** @property tab the tab to start on, if not the first. */
	@Serializable
	data class Seerr(val tab: SeerrTab? = null) : Root {
		override val destination get() = RailDestination.Seerr
	}

	@Serializable
	data object Calendar : Root {
		override val destination get() = RailDestination.Calendar
	}

	@Serializable
	data object Favorites : Root {
		override val destination get() = RailDestination.Favorites
	}

	/** @property section the section to start on, if not the first. */
	@Serializable
	data class Settings(val section: SettingsSectionId? = null) : Root {
		override val destination get() = RailDestination.Settings
	}

	/** The movies or shows of one genre, studio or library. */
	@Serializable
	data class Category(val library: LibraryKind, val kind: CategoryKind, val id: UUID, val name: String) : Route

	/**
	 * The details of an item in the library.
	 *
	 * @property kind what the item is, when that is already known. The page looks it up otherwise.
	 * @property season the season a series page starts on.
	 */
	@Serializable
	data class Item(val id: UUID, val kind: BaseItemKind? = null, val season: UUID? = null) : Route

	@Serializable
	data class SeerrSearch(val query: String = "") : Route

	/**
	 * A movie or series that may not be in the library, by its id on TMDB.
	 *
	 * @property asks opens the request menu at once, if the title can be requested.
	 * @property request the own request the page is about, by its number. The newest one otherwise.
	 */
	@Serializable
	data class SeerrTitle(val isMovie: Boolean, val tmdbId: Int, val asks: Boolean = false, val request: Int? = null) : Route

	@Serializable
	data class SeerrPerson(val tmdbId: Int) : Route
}

@Serializable
enum class LibraryKind(val item: BaseItemKind) { Movies(BaseItemKind.MOVIE), Shows(BaseItemKind.SERIES) }

@Serializable
enum class CategoryKind { Genre, Studio, Library }

/** The page a rail item opens. The avatar does not open a page. */
val RailDestination.route: Route.Root?
	get() = when (this) {
		RailDestination.Search -> Route.Search()
		RailDestination.Home -> Route.Home
		RailDestination.Movies -> Route.Movies()
		RailDestination.Shows -> Route.Shows()
		RailDestination.Seerr -> Route.Seerr()
		RailDestination.Calendar -> Route.Calendar
		RailDestination.Favorites -> Route.Favorites
		RailDestination.Settings -> Route.Settings()
		RailDestination.Profile -> null
	}
