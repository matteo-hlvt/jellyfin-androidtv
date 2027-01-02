package app.crackflix.tv.item

import androidx.lifecycle.viewModelScope
import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.ItemChanges
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.detail.DetailSheet
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.userData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.data.model.DataRefreshService
import org.jellyfin.androidtv.data.repository.ItemMutationRepository
import org.jellyfin.sdk.model.api.AudioSpatialFormat
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaProtocol
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaSourceType
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamProtocol
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.jellyfin.sdk.model.api.VideoRange
import org.jellyfin.sdk.model.api.VideoRangeType
import java.util.UUID
import kotlin.coroutines.EmptyCoroutineContext

/** Answers from memory. Every function can be replaced, for example by one that throws. */
class FakeItemPages : ItemPageRepository {
	val added = mutableListOf<Pair<UUID, UUID>>()
	val created = mutableListOf<String>()
	val deleted = mutableListOf<UUID>()

	var onSeasons: suspend () -> List<BaseItemDto> = { emptyList() }
	var onEpisodes: suspend (UUID) -> List<BaseItemDto> = { emptyList() }
	var onNeighbours: suspend () -> List<BaseItemDto> = { emptyList() }
	var onSimilar: suspend () -> List<BaseItemDto> = { emptyList() }
	var onTrailers: suspend () -> List<BaseItemDto> = { emptyList() }
	var onExtras: suspend () -> List<BaseItemDto> = { emptyList() }
	var onPlayMethod: suspend (String) -> PlayMethod? = { null }
	var onPlaylists: suspend () -> List<BaseItemDto> = { emptyList() }
	var onDelete: suspend () -> Unit = {}

	override suspend fun seasons(series: UUID) = onSeasons()
	override suspend fun episodes(series: UUID, season: UUID) = onEpisodes(season)
	override suspend fun neighbours(series: UUID, episode: UUID) = onNeighbours()
	override suspend fun similar(item: UUID) = onSimilar()
	override suspend fun trailers(item: UUID) = onTrailers()
	override suspend fun extras(item: UUID) = onExtras()
	override suspend fun libraryOf(item: UUID) = "Movies"
	override suspend fun playMethod(item: UUID, source: String) = onPlayMethod(source)
	override suspend fun playlists() = onPlaylists()

	override suspend fun addToPlaylist(playlist: UUID, item: UUID) {
		added += playlist to item
	}

	override suspend fun createPlaylist(name: String, item: UUID) {
		created += name
	}

	override suspend fun delete(item: UUID) {
		onDelete()
		deleted += item
	}
}

class FakeMutations : ItemMutationRepository {
	/** "played true" in the order the server heard about it. */
	val sent = mutableListOf<String>()
	var onSend: suspend () -> Unit = {}

	override suspend fun setFavorite(item: UUID, favorite: Boolean) = send("favorite", favorite).copy(isFavorite = favorite)
	override suspend fun setPlayed(item: UUID, played: Boolean) = send("played", played).copy(played = played)

	private suspend fun send(what: String, value: Boolean): UserItemDataDto {
		sent += "$what $value"
		onSend()
		return userData()
	}
}

/**
 * A detail page with everything around it.
 *
 * @param requestScope for questions to the request server that outlive the page.
 */
internal class TestItemPage(
	private val route: Route.Item,
	deployment: Deployment = Deployment(),
	private val requests: RequestServer = RequestServer(null, CoroutineScope(EmptyCoroutineContext)),
	private val requestScope: CoroutineScope = CoroutineScope(EmptyCoroutineContext),
) {
	val library = FakeLibrary()
	val repository = FakeItemPages()
	val mutations = FakeMutations()
	val refresh = DataRefreshService()
	val clock = TestClock()
	val events = mutableListOf<ItemEvent>()
	var hasExternalTrailer = false

	/** The profile that is signed in. */
	var profile: UUID? = id(1)

	private val text = MediaText(TestStrings, clock)
	private val art = ItemArt(testApi())
	private val media = MediaMapper(art, text, TestStrings, clock)
	private val itemText = ItemText(TestStrings, text, clock)
	private val versions = VersionMapper(TestStrings, itemText)
	private val parts = ItemPartsMapper(media, versions, itemText, text, TestStrings)
	val pages = ItemPageMapper(
		mapper = media,
		art = art,
		parts = parts,
		versions = versions,
		seriesPage = SeriesPageMapper(media, art, parts, itemText, text, TestStrings),
		personPage = PersonPageMapper(media, art, parts, itemText, text, TestStrings, deployment),
		itemText = itemText,
		text = text,
		strings = TestStrings,
	)

	val viewModel by lazy {
		ItemViewModel(
			route = route,
			library = library,
			repository = repository,
			changes = ItemChanges(mutations, refresh),
			dataRefreshService = refresh,
			strings = TestStrings,
			pages = pages,
			loaders = PageLoaderFactory(library, refresh, clock),
			discovery = Discovery(requests, QuietRequestAccess(requests, requestScope, clock), RequestMapper(text)),
			hasExternalTrailer = { hasExternalTrailer },
			profile = { profile },
			clock = clock,
		)
	}

	val page get() = viewModel.page.value
	val movie get() = (page as ItemPage.Movie).state
	val series get() = (page as ItemPage.Series).state
	val episode get() = (page as ItemPage.Episode).state
	val person get() = (page as ItemPage.Person).state
	val collection get() = (page as ItemPage.Collection).state

	fun show() = apply {
		viewModel.viewModelScope.launch { viewModel.events.collect { events += it } }
		viewModel.onShow()
	}
}

val List<DetailAction>.labels get() = map { it.label }
fun List<DetailAction>.find(id: String) = firstOrNull { it.id == id }
fun Map<String, DetailSheet>.menu() = (getValue(ItemAction.More) as DetailSheet.Menu).options.map { it.id }

fun movie(number: Int, name: String = "Glasshouse", position: Long = 0) =
	item(number, BaseItemKind.MOVIE, name, userData = userData(position)).copy(
		runTimeTicks = 120 * TicksPerMinute,
		mediaSources = listOf(source(number)),
	)

/** A season whose number is the last digit of its id. */
fun season(number: Int, name: String = "Season ${number % 10}") =
	item(number, BaseItemKind.SEASON, name).copy(indexNumber = number % 10, seriesId = id(1), seriesName = "Nightjar")

/** A file of the item with the same number. */
fun source(
	number: Int,
	name: String? = null,
	width: Int = 1920,
	height: Int = 1080,
	size: Long = 9_400_000_000,
	range: VideoRangeType = VideoRangeType.SDR,
	streams: List<MediaStream> = emptyList(),
) = MediaSourceInfo(
	id = id(number).toString().replace("-", ""),
	name = name,
	size = size,
	bitrate = 24_000_000,
	protocol = MediaProtocol.FILE,
	type = MediaSourceType.DEFAULT,
	isRemote = false,
	readAtNativeFramerate = false,
	ignoreDts = false,
	ignoreIndex = false,
	genPtsInput = false,
	supportsTranscoding = true,
	supportsDirectStream = true,
	supportsDirectPlay = true,
	isInfiniteStream = false,
	requiresOpening = false,
	requiresClosing = false,
	requiresLooping = false,
	supportsProbing = true,
	transcodingSubProtocol = MediaStreamProtocol.HTTP,
	hasSegments = false,
	mediaStreams = streams +
		stream(MediaStreamType.VIDEO, "hevc")
			.copy(width = width, height = height, realFrameRate = 23.976f, bitDepth = 10, videoRangeType = range),
)

fun stream(type: MediaStreamType, codec: String, language: String? = null, channels: Int? = null, index: Int = 0) = MediaStream(
	type = type,
	codec = codec,
	language = language,
	channels = channels,
	index = index,
	videoRange = VideoRange.UNKNOWN,
	videoRangeType = VideoRangeType.UNKNOWN,
	audioSpatialFormat = AudioSpatialFormat.NONE,
	isInterlaced = false,
	isDefault = false,
	isForced = false,
	isHearingImpaired = false,
	isExternal = false,
	isTextSubtitleStream = false,
	supportsExternalStream = false,
)
