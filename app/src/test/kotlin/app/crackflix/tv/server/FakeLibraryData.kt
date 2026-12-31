package app.crackflix.tv.server

import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.item.source
import app.crackflix.tv.item.stream
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.NameGuidPair
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.TrickplayInfoDto
import org.jellyfin.sdk.model.api.VideoRangeType
import java.time.LocalDateTime
import java.util.UUID

/** The library behind [FakeJellyfin]: 60 movies, 12 series and the people in them. */
class FakeLibraryData {
	val movieLibrary = view(100, "Movies", CollectionType.MOVIES)
	val showLibrary = view(101, "TV Shows", CollectionType.TVSHOWS)
	val musicLibrary = view(102, "Music", CollectionType.MUSIC)
	val views = mutableListOf(movieLibrary, showLibrary, musicLibrary)

	val genres = listOf("Drama", "Thriller", "Science Fiction", "Comedy", "Crime").mapIndexed { index, name ->
		item(200 + index, BaseItemKind.GENRE, name)
	}
	val studios = listOf("Northlight", "Harbour Television", "Aperture")
		.mapIndexed { index, name -> item(220 + index, BaseItemKind.STUDIO, name) }

	val people = PeopleNames.mapIndexed { index, name ->
		item(300 + index, BaseItemKind.PERSON, name).copy(
			imageTags = mapOf(ImageType.PRIMARY to "p"),
			overview = "$name grew up by the sea and started on stage before moving to film.",
			premiereDate = LocalDateTime.of(1974 + index, 3, 9, 12, 0),
			productionLocations = listOf("Bergen, Norway"),
		)
	}.toMutableList()

	val movies: MutableList<BaseItemDto> = MovieNames.mapIndexed { index, name ->
		item(1000 + index, BaseItemKind.MOVIE, name).copy(
			parentId = movieLibrary.id,
			sortName = name.lowercase().removePrefix("the "),
			productionYear = 2025 - index % 24,
			officialRating = listOf("PG-13", "R", "PG")[index % 3],
			runTimeTicks = (92 + index % 50) * TicksPerMinute,
			communityRating = 6.1f + index % 30 / 10f,
			criticRating = 55f + index % 43,
			overview = "$name follows two strangers who find out that the house they share remembers more than either of them.",
			genres = listOf(genres[index % genres.size].name!!, genres[(index + 2) % genres.size].name!!),
			genreItems = listOf(genres[index % genres.size], genres[(index + 2) % genres.size]).map { NameGuidPair(it.name, it.id) },
			studios = listOf(studios[index % studios.size]).map { NameGuidPair(it.name, it.id) },
			people = cast(index),
			imageTags = mapOf(ImageType.PRIMARY to "p"),
			backdropImageTags = listOf("b"),
			mediaType = MediaType.VIDEO,
			dateCreated = DateAdded.minusDays(index.toLong()),
			premiereDate = LocalDateTime.of(2025 - index % 24, 5, 12, 12, 0),
			providerIds = mapOf("Tmdb" to "${9000 + index}"),
			isFolder = false,
		)
	}.toMutableList()

	val series: MutableList<BaseItemDto> = SeriesNames.mapIndexed { index, name ->
		item(3000 + index, BaseItemKind.SERIES, name).copy(
			parentId = showLibrary.id,
			sortName = name.lowercase().removePrefix("the "),
			productionYear = 2015 + index % 9,
			officialRating = "TV-MA",
			childCount = Seasons,
			status = if (index % 2 == 0) "Continuing" else "Ended",
			communityRating = 7.2f + index % 20 / 10f,
			overview = "In $name a small town learns that nothing stays buried, least of all the people who did the digging.",
			genres = listOf(genres[index % genres.size].name!!),
			genreItems = listOf(NameGuidPair(genres[index % genres.size].name, genres[index % genres.size].id)),
			studios = listOf(studios[index % studios.size]).map { NameGuidPair(it.name, it.id) },
			people = cast(index),
			imageTags = mapOf(ImageType.PRIMARY to "p", ImageType.THUMB to "t"),
			backdropImageTags = listOf("b"),
			dateCreated = DateAdded.minusDays(index.toLong()),
			providerIds = mapOf("Tmdb" to "${8000 + index}"),
			isFolder = true,
		)
	}.toMutableList()

	val seasons: List<BaseItemDto> = series.flatMapIndexed { index, series ->
		(1..Seasons).map { number ->
			item(4000 + index * 10 + number, BaseItemKind.SEASON, "Season $number").copy(
				parentId = series.id,
				seriesId = series.id,
				seriesName = series.name,
				indexNumber = number,
				imageTags = mapOf(ImageType.PRIMARY to "p"),
				childCount = Episodes,
				isFolder = true,
			)
		}
	}

	val episodes: MutableList<BaseItemDto> = seasons.flatMapIndexed { index, season ->
		val series = series.first { it.id == season.seriesId }
		(1..Episodes).map { number ->
			item(5000 + index * 20 + number, BaseItemKind.EPISODE, EpisodeNames[(index + number) % EpisodeNames.size]).copy(
				parentId = season.id,
				seasonId = season.id,
				seasonName = season.name,
				seriesId = series.id,
				seriesName = series.name,
				seriesPrimaryImageTag = "p",
				parentIndexNumber = season.indexNumber,
				indexNumber = number,
				runTimeTicks = (44 + number) * TicksPerMinute,
				overview = "The town wakes up to news nobody expected, and somebody has to answer for it.",
				communityRating = 7.8f,
				people = cast(index),
				imageTags = mapOf(ImageType.PRIMARY to "p"),
				parentBackdropItemId = series.id,
				parentBackdropImageTags = listOf("b"),
				mediaType = MediaType.VIDEO,
				premiereDate = LocalDateTime.of(2024, 1, 3, 12, 0).plusWeeks(index * 10L + number),
				isFolder = false,
			)
		}
	}.toMutableList()

	/** Collections with the ids of what is in them. */
	val collections = mapOf(
		item(600, BaseItemKind.BOX_SET, "The Coast Trilogy").copy(
			imageTags = mapOf(ImageType.PRIMARY to "p"),
			overview = "Three stories on the same stretch of coast, told by the people who stayed.",
			genres = listOf("Drama", "Thriller"),
			isFolder = true,
		) to listOf(movies[1].id, movies[14].id, movies[35].id, series[1].id),
	)

	val playlists = mutableListOf(
		item(700, BaseItemKind.PLAYLIST, "Friday night").copy(childCount = 12, mediaType = MediaType.VIDEO),
		item(701, BaseItemKind.PLAYLIST, "Somebody else’s").copy(childCount = 4, mediaType = MediaType.VIDEO),
	)

	/** The files of an item. The first movie comes in two versions, of which the second is an item with an id of its own. */
	fun sourcesOf(item: BaseItemDto): List<MediaSourceInfo> = when (item.id) {
		movies[0].id, id(SecondVersion) -> listOf(
			file(id(SecondVersion), "2160p Remux", 3840, 48_200_000_000, 54_000_000, VideoRangeType.HDR10),
			file(movies[0].id, "1080p WEB-DL", 1920, 9_400_000_000, 11_000_000, VideoRangeType.SDR),
		)
		else -> listOf(file(item.id, "${item.name} (${item.productionYear}) 1080p WEB-DL", 1920, 4_700_000_000, 8_400_000, VideoRangeType.SDR))
	}

	/** [item] with everything the player needs to know. */
	fun playable(item: BaseItemDto): BaseItemDto {
		val sources = sourcesOf(item)
		val minutes = item.runTimeTicks!! / TicksPerMinute
		return item.copy(
			mediaSources = sources,
			mediaStreams = sources.first().mediaStreams,
			chapters = ChapterNames.mapIndexed { index, name ->
				ChapterInfo(minutes * index / ChapterNames.size * TicksPerMinute, name, imageDateModified = DateAdded)
			},
			trickplay = sources.associate { source ->
				val pictures = TrickplayInfoDto(ThumbnailWidth, ThumbnailHeight, 4, 4, (minutes * 6).toInt(), 10_000, 1)
				source.id!! to mapOf("$ThumbnailWidth" to pictures)
			},
		)
	}

	/** Whether every file has a second English track. */
	var hasCommentary = false

	/** The movie as its second version. */
	fun versionOf(id: UUID): BaseItemDto? = movies.first().takeIf { id == id(SecondVersion) }?.copy(id = id)

	private fun file(id: UUID, name: String, width: Int, size: Long, bitrate: Int, range: VideoRangeType) = source(
		number = id.leastSignificantBits.toInt(),
		name = name,
		width = width,
		height = width * 9 / 16,
		size = size,
		range = range,
		streams = listOfNotNull(
			stream(MediaStreamType.AUDIO, "eac3", "eng", channels = 6, index = 1),
			stream(MediaStreamType.SUBTITLE, "subrip", "eng", index = 2),
			stream(MediaStreamType.SUBTITLE, "subrip", "dut", index = 3),
			stream(MediaStreamType.AUDIO, "aac", "eng", channels = 2, index = 4).takeIf { hasCommentary },
		),
	).copy(bitrate = bitrate)

	/** Deleted scenes and the like, by the id of their title. */
	val extras = mutableMapOf<UUID, List<BaseItemDto>>()

	val all: List<BaseItemDto> get() =
		views + genres + studios + people + movies + series + seasons + episodes + collections.keys + playlists + extras.values.flatten()

	private fun cast(seed: Int) = (0 until 5).map { offset ->
		val person = people[(seed + offset) % people.size]
		BaseItemPerson(
			id = person.id,
			name = person.name,
			role = if (offset == 0) null else listOf("Ada", "The keeper", "Inspector Vale", "Sam")[offset - 1],
			type = if (offset == 0) PersonKind.DIRECTOR else PersonKind.ACTOR,
			primaryImageTag = "p",
		)
	}

	private fun view(number: Int, name: String, type: CollectionType) = item(number, BaseItemKind.COLLECTION_FOLDER, name, type).copy(
		displayPreferencesId = id(number).toString(),
		imageTags = mapOf(ImageType.PRIMARY to "p"),
		isFolder = true,
	)

	companion object {
		const val ThumbnailWidth = 240
		const val ThumbnailHeight = 135
		private const val SecondVersion = 1900
		private const val Seasons = 3
		private const val Episodes = 8

		private val DateAdded = LocalDateTime.of(2026, 5, 1, 12, 0)
		private val ChapterNames = listOf("Cold open", "The island", "The keeper’s log", "Low tide", "Credits")

		private val MovieNames = listOf(
			"Glasshouse", "Low Tide", "The Quiet Meridian", "Paper Moons", "Ashfall", "Northern Lines", "Vantage", "A Winter Ledger", "Halcyon",
			"Ember & Oak", "Second Sun", "The Long Interval", "Marrow", "Copperline", "Saltwater Hymn", "Undertow", "Blind Harbour", "Zenith",
			"Cartographers", "Driftwood", "Echo Valley", "Foxglove", "Gravel Road", "Hollow Crown", "Iron Orchard", "Juniper", "Kestrel", "Lanterns",
			"Midnight Ferry", "Nocturne", "Obsidian", "Parallax", "Quicksilver", "Redwater", "Signal Hill", "Tideline", "Umbra", "Violet Hour",
			"Wayfinder", "Yearling", "The Extraordinarily Long Voyage of the Meridian Star and Everyone Who Sailed Aboard Her", "12 Winters",
			"Afterglow", "Borderland", "Cinder", "Dovetail", "Eventide", "Firebreak", "Gale Warning", "Hinterland", "Inlet", "Jetty", "Keepsake",
			"Longshore", "Millrace", "Nightfall", "Overgrowth", "Pinewood", "Riverbed", "Snowline",
		)
		private val SeriesNames = listOf(
			"Nightjar", "The Hollow Coast", "Second Shift", "Orchard Lane", "Meridian Station", "Wolf Moon", "Cold Harbor", "The Understudy",
			"Glass Towers", "Brightwater", "Static", "Farrow & Finch",
		)
		private val PeopleNames = listOf("Iris Halloran", "Tomas Reyes", "Mina Okafor", "Jonas Lindqvist", "Claire Dubois", "Arjun Mehta")
		private val EpisodeNames = listOf(
			"Pilot Light", "What the Tide Brought", "Common Ground", "The Second Key", "Ghost Notes", "Holding Pattern", "Embers",
			"Landfall", "The Ledger", "Afterimage", "Dead Reckoning",
		)
	}
}
