package app.crackflix.tv.item

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.defaultSource
import app.crackflix.tv.library.remaining
import app.crackflix.tv.ui.detail.DetailProblem
import app.crackflix.tv.ui.detail.VersionsSheet
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.PlayAccess
import org.jellyfin.sdk.model.api.PlayMethod
import java.util.UUID
import kotlin.time.Duration

/**
 * Everything a detail page knows so far, as the server sent it. Parts arrive on their own: null means there is no answer yet, and a
 * part that could not be loaded is empty.
 */
data class ItemDetails(
	val kind: BaseItemKind? = null,
	val item: BaseItemDto? = null,
	val problem: DetailProblem? = null,

	/** What the user asked for and the server may not know yet. */
	val watched: Boolean? = null,
	val favorite: Boolean? = null,

	/** The version the user picked, which is an item of its own. */
	val version: BaseItemDto? = null,
	/** How the server says this device plays a file, by the id of its media source. */
	val playMethods: Map<String, PlayMethod> = emptyMap(),
	val library: String? = null,

	val hasExternalTrailer: Boolean = false,
	val trailers: List<BaseItemDto>? = null,
	val extras: List<BaseItemDto>? = null,
	val similar: List<BaseItemDto>? = null,
	val playlists: PlaylistsPart = PlaylistsPart(),

	val series: SeriesPart = SeriesPart(),
	val episode: EpisodePart = EpisodePart(),
	val person: PersonPart? = null,
	/** What is in a collection. */
	val titles: List<BaseItemDto>? = null,

	/** What the request server adds, if this profile is connected to it. */
	val discover: DiscoverPart = DiscoverPart(),

	/** Raised when the page starts over at its primary action. */
	val visit: Int = 0,
) {
	/** The item with what the user just changed about it. */
	val current: BaseItemDto?
		get() {
			val data = item?.userData ?: return item
			if (watched == null && favorite == null) return item
			return item.copy(
				userData = data.copy(
					isFavorite = favorite ?: data.isFavorite,
					played = watched ?: data.played,
					// The server forgets the position in both cases.
					playbackPositionTicks = if (watched == null) data.playbackPositionTicks else 0,
					unplayedItemCount = when (watched) {
						null -> data.unplayedItemCount
						true -> 0
						false -> item.recursiveItemCount
					},
				),
			)
		}

	/** The item whose file plays: the picked version, or the title itself. */
	val shown: BaseItemDto? get() = version ?: current

	/** What is left to watch. A version has a position of its own; without one it goes on where the title was left. */
	val remaining: Duration? get() = version?.remaining ?: current?.remaining

	val source: MediaSourceInfo? get() = shown?.defaultSource

	/** The episode a series continues with. Without an answer from the server that is the first one there is. */
	val nextEpisode: BaseItemDto?
		get() = series.next ?: series.firstSeason?.let { series.episodes[it.id] }?.firstOrNull { it.isAvailable }
}

/** The playlists the user can add a title to. */
data class PlaylistsPart(val items: List<BaseItemDto>? = null, val hasFailed: Boolean = false)

data class SeriesPart(
	/** Whether the server has said how the series continues. [next] is null when it has nothing to suggest. */
	val isNextKnown: Boolean = false,
	val next: BaseItemDto? = null,
	/** Specials last, and before those the newest season first. */
	val seasons: List<BaseItemDto>? = null,
	val seasonsFailure: Failure? = null,
	val selected: UUID? = null,
	/** Episodes of the seasons that were opened. */
	val episodes: Map<UUID, List<BaseItemDto>> = emptyMap(),
	val failures: Map<UUID, Failure> = emptyMap(),
) {
	/** Where the story starts. */
	val firstSeason: BaseItemDto? get() = seasons?.run { lastOrNull { !it.isSpecials } ?: lastOrNull() }
}

data class EpisodePart(
	val series: BaseItemDto? = null,
	/** All episodes of its season. */
	val season: List<BaseItemDto> = emptyList(),
	val previous: BaseItemDto? = null,
	val next: BaseItemDto? = null,
)

data class PersonPart(
	val movies: Credits = Credits(),
	val shows: Credits = Credits(),
	val episodes: Credits = Credits(),
	/** Their best titles, with everybody in them. */
	val known: List<BaseItemDto> = emptyList(),
)

/** Some [items] out of [count]. */
data class Credits(val items: List<BaseItemDto> = emptyList(), val count: Int = 0)

/** Ids of the actions and menu options of the detail pages. */
object ItemAction {
	const val Play = "play"
	const val Restart = "restart"
	const val Shuffle = "shuffle"
	const val Trailer = "trailer"
	const val Watched = "watched"
	const val Favorite = "favorite"
	const val Playlist = "list"
	const val More = "more"
	const val Versions = VersionsSheet
	const val NextEpisode = "next"
	const val PreviousEpisode = "previous"
	const val Series = "series"
	const val Season = "season"
	const val Delete = "delete"
	const val Tmdb = "tmdb"
	const val MoreSeasons = "more-seasons"
}

/** Ids of the rows below the hero. */
object ItemRow {
	const val Cast = "cast"
	const val Guests = "guests"
	const val Season = "season"
	const val Extras = "extras"
	const val Similar = "similar"
	const val Movies = "movies"
	const val Shows = "shows"
	const val Episodes = "episodes"
	const val Others = "others"
	const val Discover = "discover"
}

val BaseItemDto.isSpecials: Boolean get() = type == BaseItemKind.SEASON && indexNumber == 0

/** An episode the server only knows about: it has not aired yet or is missing. */
val BaseItemDto.isVirtual: Boolean get() = locationType == LocationType.VIRTUAL

/** Whether there is something to play, and this profile may play it. */
val BaseItemDto.isAvailable: Boolean get() = !isVirtual && playAccess != PlayAccess.NONE

val BaseItemDto.hasExtras: Boolean get() = (specialFeatureCount ?: 0) > 0
