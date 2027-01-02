package app.crackflix.tv.server

import app.crackflix.tv.id
import app.crackflix.tv.userData
import kotlinx.serialization.json.Json
import kotlinx.serialization.serializer
import mockwebserver3.Dispatcher
import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.MockWebServer
import mockwebserver3.RecordedRequest
import mockwebserver3.SocketEffect
import okhttp3.HttpUrl
import okio.Buffer
import okio.BufferedSink
import org.jellyfin.sdk.model.api.AuthenticationResult
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BrandingOptionsDto
import org.jellyfin.sdk.model.api.DisplayPreferencesDto
import org.jellyfin.sdk.model.api.LocationType
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentDtoQueryResult
import org.jellyfin.sdk.model.api.PlaybackInfoDto
import org.jellyfin.sdk.model.api.PlaybackInfoResponse
import org.jellyfin.sdk.model.api.PlaybackStopInfo
import org.jellyfin.sdk.model.api.PlaylistCreationResult
import org.jellyfin.sdk.model.api.PlaylistUserPermissions
import org.jellyfin.sdk.model.api.PublicSystemInfo
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.QuickConnectResult
import org.jellyfin.sdk.model.api.RecommendationDto
import org.jellyfin.sdk.model.api.RecommendationType
import org.jellyfin.sdk.model.api.ScrollDirection
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.SubtitlePlaybackMode
import org.jellyfin.sdk.model.api.SyncPlayUserAccessType
import org.jellyfin.sdk.model.api.UserConfiguration
import org.jellyfin.sdk.model.api.UserDto
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.jellyfin.sdk.model.api.UserPolicy
import java.awt.Color
import java.awt.GradientPaint
import java.awt.Graphics2D
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import javax.imageio.ImageIO
import kotlin.math.absoluteValue

/**
 * A Jellyfin server with a small library and two ordinary users. It answers with the models of the SDK, so everything between the
 * screens and the network is the code of the real app.
 */
class FakeJellyfin : AutoCloseable {
	private val server = MockWebServer()
	private val json = Json { explicitNulls = false }

	val serverId: UUID = id(1)
	val userA = user(11, "Anna")

	/** The only one who may watch live TV. */
	val userB = user(12, "Bram").run { copy(policy = policy!!.copy(enableLiveTvAccess = true)) }
	val library = FakeLibraryData()
	val url: String get() = server.url("/").toString().trimEnd('/')

	/** "GET /Items/…" in the order they came in. */
	val requests = CopyOnWriteArrayList<String>()

	/** Drops every connection, like a server that is down. */
	@Volatile
	var isOffline = false

	/** Tags of the pictures that users have. */
	val pictures = ConcurrentHashMap<UUID, String>()

	/** Questions for such a picture, which are not in [requests]. */
	val pictureRequests = CopyOnWriteArrayList<String>()

	/** Runs before each answer. A test can keep the app waiting in here. */
	@Volatile
	var beforeAnswer: (request: String) -> Unit = {}

	/** What the user of the token watched, by user and item. */
	val watched = ConcurrentHashMap<Pair<UUID, UUID>, UserItemDataDto>()

	/** What each user chose in the settings that are kept on the server, by name. */
	val settings = ConcurrentHashMap<UUID, Map<String, String?>>()

	/** Whether those settings can be changed. */
	@Volatile
	var acceptsSettings = true
	/** Whether the sign-in page gets a picture. */
	@Volatile
	var hasSplashscreen = false
	var resume: List<UUID> = emptyList()
	var nextUp: List<UUID> = emptyList()

	/** Videos to play before every movie. */
	var trailers: List<UUID> = emptyList()

	/** Programs on television now. */
	var onNow: List<BaseItemDto> = emptyList()

	/** Users whose sign-in was taken back. */
	val signedOut = mutableSetOf<UUID>()

	/** Which other movies the next recommendations start from. The real server picks them at random. */
	@Volatile
	var recommendationOffset = 0

	/** Intros, credits and other parts of an item. */
	val segments = mutableMapOf<UUID, List<MediaSegmentDto>>()

	/** What the app said about where it stopped playing. */
	val stops = CopyOnWriteArrayList<PlaybackStopInfo>()

	/** Whether the app got pictures for its scrubber. */
	val hasSentThumbnails get() = requests.any { "/Trickplay/" in it }

	/** Whether items can be played. */
	@Volatile
	var isPlayable = true

	/** Whether files are converted, with only one of their audio tracks. */
	@Volatile
	var isConverting = false

	/** The audio track the app asked for with every stream. */
	val audioRequests = CopyOnWriteArrayList<Int?>()

	/** Items a user may delete. */
	val deletable = mutableSetOf<UUID>()

	/** Whether a code that a user of the app approves exists. Another server may have asked for it. */
	@Volatile
	var acceptsCode: (code: String, user: UserDto) -> Boolean = { _, _ -> true }

	/** Codes that users of the app approved, with the user. */
	val approvedCodes = CopyOnWriteArrayList<Pair<String, UUID>>()

	/** Codes that were handed out, with their secret as the key. */
	val quickConnect = ConcurrentHashMap<String, String>()
	private val approvals = ConcurrentHashMap<String, UserDto>()

	fun start() = apply {
		server.dispatcher = object : Dispatcher() {
			override fun dispatch(request: RecordedRequest): MockResponse {
				if (isOffline) return MockResponse.Builder().onResponseStart(SocketEffect.CloseSocket()).build()
				val line = "${request.method} ${request.target}"
				if ("/Images/" !in request.url.encodedPath) requests += line
				beforeAnswer(line)
				return answer(request)
			}
		}
		server.start()
	}

	override fun close() = server.close()

	fun tokenOf(user: UserDto) = "token-${user.name}"

	/** Approves the code of the last attempt, as [user] would on a phone. */
	fun approve(code: String, user: UserDto) {
		approvals[quickConnect.entries.first { it.value == code }.key] = user
	}

	private fun answer(request: RecordedRequest): MockResponse {
		val path = request.url.pathSegments
		val user = request.headers["Authorization"]?.let { header -> listOf(userA, userB).find { "Token=\"${tokenOf(it)}\"" in header } }
			?.takeIf { it.id !in signedOut }
		return when (path.first()) {
			"UserImage" -> image("picture of a user").also { pictureRequests += request.target }
			"System" -> ok(publicInfo())
			"Branding" -> when {
				path.last() != "Splashscreen" -> ok(BrandingOptionsDto(splashscreenEnabled = hasSplashscreen))
				!hasSplashscreen -> status(NotFound)
				request.headers["If-Modified-Since"] != null -> MockResponse.Builder().code(NotModified).setHeader("Last-Modified", SplashscreenTime).build()
				else -> image("splashscreen")
			}
			"QuickConnect" -> quickConnect(path[1], request.url, user)
			"Users" -> when {
				path[1] == "AuthenticateWithQuickConnect" -> signIn(request.body?.utf8().orEmpty())
				path[1] == "Public" -> ok(listOf(userA, userB))
				user == null -> status(Unauthorized)
				else -> ok(user.copy(primaryImageTag = pictures[user.id]))
			}
			"Videos" -> if (path[2].startsWith("stream")) video(UUID.fromString(path[1]), request.headers["Range"]) else thumbnails(path.last())
			else -> when {
				path.size > 2 && path[2] == "Images" -> image(path[1])
				user == null -> status(Unauthorized)
				else -> library(request, path, user)
			}
		}
	}

	private fun quickConnect(action: String, url: HttpUrl, user: UserDto?): MockResponse {
		fun result(secret: String) = QuickConnectResult(
			authenticated = approvals.containsKey(secret),
			secret = secret,
			code = quickConnect.getValue(secret),
			deviceId = "",
			deviceName = "",
			appName = "",
			appVersion = "",
			dateAdded = LocalDateTime.now(),
		)
		return when (action) {
			"Initiate" -> {
				val secret = UUID.randomUUID().toString()
				quickConnect[secret] = "%06d".format(420_420 + quickConnect.size)
				ok(result(secret))
			}
			"Connect" -> url.queryParameter("secret")!!.let { if (quickConnect.containsKey(it)) ok(result(it)) else status(NotFound) }
			"Authorize" -> url.queryParameter("code")!!.let { code ->
				when {
					user == null -> status(Unauthorized)
					!acceptsCode(code, user) -> status(NotFound)
					else -> ok(true).also { approvedCodes += code to user.id }
				}
			}
			else -> status(NotFound)
		}
	}

	private fun signIn(body: String): MockResponse {
		val user = approvals.entries.find { it.key in body }?.value ?: return status(Unauthorized)
		return ok(AuthenticationResult(user = user, accessToken = tokenOf(user), serverId = serverId.toString()))
	}

	@Suppress("CyclomaticComplexMethod")
	private fun library(request: RecordedRequest, path: List<String>, user: UserDto): MockResponse {
		val url = request.url
		fun of(ids: List<UUID>) = result(ids.mapNotNull(::find), user, url)
		return when {
			path[0] == "UserViews" -> result(library.views, user, url)
			path[0] == "DisplayPreferences" -> displayPreferences(request, path[1], user)
			path[0] == "UserItems" && path[1] == "Resume" -> of(if (url.queryParameter("mediaTypes") == "Video") resume else emptyList())
			path[0] == "UserFavoriteItems" -> mark(user, path[1]) { it.copy(isFavorite = request.method == "POST") }
			path[0] == "UserPlayedItems" -> mark(user, path[1]) { it.copy(played = request.method == "POST", playbackPositionTicks = 0) }
			path[0] == "Shows" && path[1] == "NextUp" ->
				of(nextUp.filter { id -> url.id("seriesId").let { it == null || find(id)?.seriesId == it } })
			path[0] == "Shows" && path[1] == "Upcoming" -> of(emptyList())
			path[0] == "Shows" && path[2] == "Seasons" -> result(library.seasons.filter { it.seriesId.toString() == path[1] }, user, url)
			path[0] == "Shows" && path[2] == "Episodes" -> {
				val isComplete = url.queryParameterValues("fields").any { "MediaSources" in it.orEmpty() }
				result(episodes(path[1], url).map { episode -> if (isComplete) complete(episode.id)!! else episode }, user, url)
			}
			path[0] == "Items" && path.size == 1 -> result(query(url, user), user, url)
			path[0] == "Items" && path[1] == "Filters" -> ok(filters(query(url, user)))
			path[0] == "Items" && path[1] == "Latest" -> ok(latest(url).map { it.forUser(user) })
			path[0] == "Items" && path.size == 2 && request.method == "DELETE" -> delete(UUID.fromString(path[1]))
			path[0] == "Items" && path.size == 2 -> complete(UUID.fromString(path[1]))?.let { ok(it.forUser(user)) } ?: status(NotFound)
			path[0] == "Items" && path[2] == "Ancestors" -> ok(ancestors(UUID.fromString(path[1])))
			path[0] == "Items" && path[2] == "PlaybackInfo" -> playbackInfo(UUID.fromString(path[1]), json.decodeFromString(request.body!!.utf8()))
			path[0] == "Playlists" -> playlists(request, path)
			path[0] == "Items" && path[2] == "Similar" -> result(library.movies.drop(3).take(12), user, url)
			path[0] == "Items" && path[2] == "Intros" -> of(trailers)
			path[0] == "Items" && path[2] == "LocalTrailers" -> ok(emptyList<BaseItemDto>())
			path[0] == "Items" && path[2] == "SpecialFeatures" -> ok(library.extras[UUID.fromString(path[1])].orEmpty())
			path[0] == "Items" -> result(emptyList(), user, url)
			path[0] == "Persons" && path.size > 1 -> library.people.find { it.name == path[1] }?.let { ok(it) } ?: status(NotFound)
			path[0] == "Persons" -> result(library.people.filter { url.isMatch(it, user) }, user, url)
			path[0] == "Genres" ->
				result(counted(library.genres, url) { item, genre -> item.genreItems.orEmpty().any { it.id == genre.id } }, user, url)
			path[0] == "Studios" ->
				result(counted(library.studios, url) { item, studio -> item.studios.orEmpty().any { it.id == studio.id } }, user, url)
			path[0] == "Movies" -> ok(recommendations(user))
			path[0] == "LiveTv" && path[1] == "Programs" -> {
				val hasChannel = url.queryParameterValues("fields").any { "ChannelInfo" in it.orEmpty() }
				result(onNow.map { if (hasChannel) it else it.copy(channelName = null) }, user, url)
			}
			path[0] == "LiveTv" && path.size > 2 -> complete(UUID.fromString(path[2]))?.let { ok(it) } ?: status(NotFound)
			path[0] == "LiveTv" -> result(emptyList(), user, url)
			path[0] == "MediaSegments" -> segments[UUID.fromString(path[1])].orEmpty().let { ok(MediaSegmentDtoQueryResult(it, it.size, 0)) }
			path[0] == "Sessions" -> {
				if (path.last() == "Stopped") stops += json.decodeFromString<PlaybackStopInfo>(request.body!!.utf8())
				status(NoContent)
			}
			else -> status(NotFound)
		}
	}

	private fun find(id: UUID) = library.all.find { it.id == id }

	/** An item with the fields the server only sends when it is asked for one. */
	private fun complete(id: UUID): BaseItemDto? {
		val item = find(id) ?: library.versionOf(id) ?: return null
		return when (item.type) {
			BaseItemKind.MOVIE, BaseItemKind.EPISODE -> if (item.locationType == LocationType.VIRTUAL) {
				item
			} else {
				library.playable(item).copy(canDelete = id in deletable, specialFeatureCount = library.extras[id]?.size)
			}
			BaseItemKind.VIDEO -> library.playable(item)
			BaseItemKind.TV_CHANNEL -> library.playable(item)
			BaseItemKind.SERIES -> item.copy(recursiveItemCount = library.episodes.count { it.seriesId == id }, canDelete = id in deletable)
			else -> item
		}
	}

	private fun ancestors(id: UUID): List<BaseItemDto> =
		generateSequence(find(id)) { item -> item.parentId?.let(::find) }.drop(1).toList()

	private fun playbackInfo(id: UUID, options: PlaybackInfoDto): MockResponse {
		audioRequests += options.audioStreamIndex
		val item = complete(id)
		if (item == null || !isPlayable) return status(ServerError)
		val sources = item.mediaSources.orEmpty().map { source ->
			if (!isConverting) return@map source
			source.copy(
				supportsDirectPlay = false,
				supportsDirectStream = false,
				transcodingUrl = "/Videos/$id/stream.wav",
				defaultAudioStreamIndex = options.audioStreamIndex ?: 1,
				// As the server has them, with the video first. A file that plays as it is really contains only sound, so there it is not.
				mediaStreams = source.mediaStreams?.sortedBy { it.index },
			)
		}
		return ok(PlaybackInfoResponse(mediaSources = sources, playSessionId = "session"))
	}

	private fun delete(id: UUID): MockResponse {
		if (id !in deletable) return status(Unauthorized)
		library.movies.removeAll { it.id == id }
		return status(NoContent)
	}

	/** The first playlist belongs to whoever asks, the others were not shared with them. */
	private fun playlists(request: RecordedRequest, path: List<String>): MockResponse {
		val isOwn = path.getOrNull(1) == library.playlists.first().id.toString()
		return when {
			path.size == 1 -> ok(PlaylistCreationResult(id(799).toString()))
			!isOwn -> status(Forbidden)
			request.method == "POST" -> status(NoContent)
			else -> ok(PlaylistUserPermissions(userId = UUID.fromString(path[3]), canEdit = true))
		}
	}

	private fun latest(url: HttpUrl) = when (url.id("parentId")) {
		library.movieLibrary.id -> library.movies
		library.showLibrary.id -> library.series
		else -> emptyList()
	}.sortedByDescending { it.dateCreated }.take(url.queryParameter("limit")?.toInt() ?: Int.MAX_VALUE)

	/** Groups with the number of titles in each, by name, without those that have none. */
	private fun counted(groups: List<BaseItemDto>, url: HttpUrl, isIn: (BaseItemDto, BaseItemDto) -> Boolean): List<BaseItemDto> {
		val kinds = url.queryParameterValues("includeItemTypes").filterNotNull().flatMap { it.split(',') }
		val titles = library.all.filter { it.type.serialName in kinds }
		return groups.map { group -> group.copy(childCount = titles.count { isIn(it, group) }) }
			.filter { it.childCount != 0 }
			.sortedBy { it.name }
	}

	private fun filters(items: List<BaseItemDto>) = QueryFiltersLegacy(
		genres = items.flatMap { it.genres.orEmpty() }.distinct().sorted(),
		tags = emptyList(),
		officialRatings = items.mapNotNull { it.officialRating }.distinct().sorted(),
		years = items.mapNotNull { it.productionYear }.distinct().sorted(),
	)

	private fun recommendations(user: UserDto) = library.movies.filter { watched[user.id to it.id]?.played == true }
		.drop(recommendationOffset)
		.take(2)
		.map { movie -> recommendation(movie, user) }

	private fun recommendation(movie: BaseItemDto, user: UserDto) = RecommendationDto(
		items = library.movies.filter { it.id != movie.id && it.genres.orEmpty().any(movie.genres.orEmpty()::contains) }
			.take(12)
			.map { it.forUser(user) },
		recommendationType = RecommendationType.SIMILAR_TO_RECENTLY_PLAYED,
		baselineItemName = movie.name,
		categoryId = movie.id,
	)

	private fun episodes(series: String, url: HttpUrl): List<BaseItemDto> {
		val season = url.id("seasonId")
		val start = url.id("startItemId")
		url.id("adjacentTo")?.let { id ->
			val all = library.episodes.filter { it.seriesId.toString() == series }
			val index = all.indexOfFirst { it.id == id }
			return all.slice((index - 1).coerceAtLeast(0)..(index + 1).coerceAtMost(all.lastIndex))
		}
		return library.episodes
			.filter { it.seriesId.toString() == series && (season == null || it.seasonId == season) }
			// Neither user has asked to see what is missing.
			.filter { it.locationType != LocationType.VIRTUAL }
			.dropWhile { start != null && it.id != start }
	}

	private fun query(url: HttpUrl, user: UserDto): List<BaseItemDto> {
		val items = library.all.filter { url.isMatch(it, user) }
		val sorted = when (url.queryParameter("sortBy")?.substringBefore(',')) {
			"SortName" -> items.sortedBy { it.sortName ?: it.name }
			"DateCreated" -> items.sortedBy { it.dateCreated }
			"CommunityRating" -> items.sortedBy { it.communityRating }
			"PremiereDate" -> items.sortedWith(compareBy({ it.premiereDate }, { it.productionYear }))
			"ProductionYear" -> items.sortedBy { it.productionYear }
			else -> items
		}
		return if (url.queryParameter("sortOrder") == "Descending") sorted.reversed() else sorted
	}

	@Suppress("CyclomaticComplexMethod")
	private fun HttpUrl.isMatch(item: BaseItemDto, user: UserDto): Boolean {
		fun matches(name: String, test: (List<String>) -> Boolean) =
			queryParameterValues(name).filterNotNull().filter { it.isNotEmpty() }.flatMap { it.split(',') }.let { it.isEmpty() || test(it) }

		val data = watched[user.id to item.id]
		return matches("ids") { item.id.toString() in it } &&
			matches("includeItemTypes") { item.type.serialName in it } &&
			matches("parentId") { (parent) ->
				item.parentId.toString() == parent || library.collections.any { (it, ids) -> it.id.toString() == parent && item.id in ids }
			} &&
			matches("genres") { names -> item.genres.orEmpty().any { it in names } } &&
			matches("genreIds") { ids -> item.genreItems.orEmpty().any { it.id.toString() in ids } } &&
			matches("studioIds") { ids -> item.studios.orEmpty().any { it.id.toString() in ids } } &&
			matches("personIds") { ids -> item.people.orEmpty().any { it.id.toString() in ids } } &&
			matches("years") { item.productionYear.toString() in it } &&
			matches("excludeItemTypes") { item.type.serialName !in it } &&
			matches("searchTerm") { item.name.orEmpty().contains(it.single(), ignoreCase = true) } &&
			matches("nameLessThan") { (item.sortName ?: item.name!!.lowercase()) < it.single().lowercase() } &&
			matches("isFavorite") { (data?.isFavorite == true).toString() in it } &&
			// Like the real server, it returns items without a file unless it is asked not to.
			matches("isMissing") { (isMissing) -> (item.locationType == LocationType.VIRTUAL).toString() == isMissing } &&
			matches("excludeLocationTypes") { item.locationType?.serialName !in it } &&
			matches("minPremiereDate") { (date) -> item.premiereDate?.let { it >= localTime(date) } == true } &&
			matches("maxPremiereDate") { (date) -> item.premiereDate?.let { it <= localTime(date) } == true } &&
			matches("filters") { filters ->
				("IsFavorite" !in filters || data?.isFavorite == true) && ("IsUnplayed" !in filters || data?.played != true)
			}
	}

	/** Items have their dates in the zone of the device too, as the SDK reads and writes them. */
	private fun localTime(date: String) = ZonedDateTime.parse(date).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()

	private fun mark(user: UserDto, item: String, change: (UserItemDataDto) -> UserItemDataDto): MockResponse {
		val key = user.id to UUID.fromString(item)
		return ok(watched.compute(key) { _, data -> change(data ?: userData()) }!!)
	}

	private fun BaseItemDto.forUser(user: UserDto): BaseItemDto {
		val unwatched = library.episodes.count { (it.seriesId == id || it.seasonId == id) && watched[user.id to it.id]?.played != true }
			.takeIf { type == BaseItemKind.SERIES || type == BaseItemKind.SEASON }
		return copy(userData = (watched[user.id to id] ?: userData()).copy(unplayedItemCount = unwatched))
	}

	private fun result(items: List<BaseItemDto>, user: UserDto, url: HttpUrl): MockResponse {
		val start = url.queryParameter("startIndex")?.toInt() ?: 0
		val limit = url.queryParameter("limit")?.toInt() ?: Int.MAX_VALUE
		val page = items.drop(start).take(limit).map { it.forUser(user) }
		return ok(BaseItemDtoQueryResult(page, totalRecordCount = items.size, startIndex = start))
	}

	private fun publicInfo() = PublicSystemInfo(
		serverName = "Fixture",
		version = "10.11.11",
		productName = "Jellyfin Server",
		id = serverId.toString().replace("-", ""),
		startupWizardCompleted = true,
	)

	private fun displayPreferences(request: RecordedRequest, id: String, user: UserDto): MockResponse {
		if (request.method == "GET") return ok(displayPreferences(id).copy(customPrefs = settings[user.id].orEmpty()))
		if (!acceptsSettings) return status(ServerError)
		if (id == "usersettings") settings[user.id] = Json.decodeFromString<DisplayPreferencesDto>(request.body!!.utf8()).customPrefs
		return status(NoContent)
	}

	private fun displayPreferences(id: String) = DisplayPreferencesDto(
		id = id,
		rememberIndexing = false,
		primaryImageHeight = 0,
		primaryImageWidth = 0,
		customPrefs = emptyMap(),
		scrollDirection = ScrollDirection.HORIZONTAL,
		showBackdrop = true,
		rememberSorting = false,
		sortOrder = SortOrder.ASCENDING,
		showSidebar = false,
		client = "emby",
	)

	private fun user(number: Int, name: String) = UserDto(
		name = name,
		id = id(number),
		serverId = id(1).toString(),
		hasPassword = true,
		hasConfiguredPassword = true,
		hasConfiguredEasyPassword = false,
		configuration = UserConfiguration(
			playDefaultAudioTrack = true,
			displayMissingEpisodes = false,
			groupedFolders = emptyList(),
			subtitleMode = SubtitlePlaybackMode.DEFAULT,
			displayCollectionsView = false,
			enableLocalPassword = false,
			orderedViews = emptyList(),
			latestItemsExcludes = emptyList(),
			myMediaExcludes = emptyList(),
			hidePlayedInLatest = false,
			rememberAudioSelections = true,
			rememberSubtitleSelections = true,
			enableNextEpisodeAutoPlay = true,
		),
		policy = UserPolicy(
			isAdministrator = false,
			isHidden = false,
			isDisabled = false,
			enableUserPreferenceAccess = true,
			enableRemoteControlOfOtherUsers = false,
			enableSharedDeviceControl = false,
			enableRemoteAccess = true,
			enableLiveTvManagement = false,
			enableLiveTvAccess = false,
			enableMediaPlayback = true,
			enableAudioPlaybackTranscoding = true,
			enableVideoPlaybackTranscoding = true,
			enablePlaybackRemuxing = true,
			forceRemoteSourceTranscoding = false,
			enableContentDeletion = false,
			enableContentDownloading = false,
			enableSyncTranscoding = false,
			enableMediaConversion = false,
			enableAllDevices = true,
			enableAllChannels = true,
			enableAllFolders = true,
			invalidLoginAttemptCount = 0,
			loginAttemptsBeforeLockout = -1,
			maxActiveSessions = 0,
			enablePublicSharing = false,
			remoteClientBitrateLimit = 0,
			authenticationProviderId = "",
			passwordResetProviderId = "",
			syncPlayAccess = SyncPlayUserAccessType.NONE,
		),
	)

	private inline fun <reified T> ok(value: T): MockResponse = MockResponse.Builder()
		.setHeader("Content-Type", "application/json")
		.body(json.encodeToString(serializer<T>(), value))
		.build()

	private fun status(code: Int) = MockResponse.Builder().code(code).build()

	/** A gradient whose colour depends on the item, so pictures can be told apart on screenshots. */
	private fun image(item: String): MockResponse = draw(ImageWidth, ImageHeight) { graphics ->
		val hue = item.hashCode().absoluteValue % 360 / 360f
		val top = Color.getHSBColor(hue, .55f, .62f)
		graphics.paint = GradientPaint(0f, 0f, top, 0f, ImageHeight.toFloat(), Color.getHSBColor(hue + .08f, .7f, .16f))
		graphics.fillRect(0, 0, ImageWidth, ImageHeight)
	}

	private fun draw(width: Int, height: Int, content: (Graphics2D) -> Unit): MockResponse {
		val picture = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
		picture.createGraphics().apply(content).dispose()
		val bytes = ByteArrayOutputStream().also { ImageIO.write(picture, "png", it) }.toByteArray()
		return MockResponse.Builder().setHeader("Content-Type", "image/png").body(Buffer().write(bytes)).build()
	}

	/**
	 * As long as the item, but silent and without a picture. A television needs a decoder for everything else, and there is none here.
	 */
	private fun video(id: UUID, range: String?): MockResponse {
		val sound = find(id)?.runTimeTicks?.div(TicksPerSecond)?.times(SampleRate) ?: return status(NotFound)
		val header = Buffer().writeUtf8("RIFF").writeIntLe((sound + WavHeader - 8).toInt()).writeUtf8("WAVEfmt ")
			.writeIntLe(16).writeShortLe(1).writeShortLe(1).writeIntLe(SampleRate).writeIntLe(SampleRate).writeShortLe(1).writeShortLe(8)
			.writeUtf8("data").writeIntLe(sound.toInt()).readByteString()
		val start = range?.removePrefix("bytes=")?.substringBefore('-')?.toLong() ?: 0
		val length = sound + WavHeader
		return MockResponse.Builder()
			.code(if (range == null) 200 else PartialContent)
			.setHeader("Content-Type", "audio/wav")
			.setHeader("Accept-Ranges", "bytes")
			.setHeader("Content-Range", "bytes $start-${length - 1}/$length")
			.body(object : MockResponseBody {
				override val contentLength = length - start

				override fun writeTo(sink: BufferedSink) {
					if (start < header.size) sink.write(header.substring(start.toInt()))
					val silence = ByteArray(SampleRate)
					var left = contentLength - (header.size - start).coerceAtLeast(0)
					while (left > 0) {
						val count = left.coerceAtMost(silence.size.toLong()).toInt()
						sink.write(silence, 0, count)
						left -= count
					}
					sink.flush()
				}
			})
			.build()
	}

	/** A sheet of small pictures that go through all colours. */
	private fun thumbnails(file: String) = draw(FakeLibraryData.ThumbnailWidth * 4, FakeLibraryData.ThumbnailHeight * 4) { graphics ->
		val sheet = file.substringBefore('.').toInt()
		repeat(16) { index ->
			val x = index % 4 * FakeLibraryData.ThumbnailWidth
			val y = index / 4 * FakeLibraryData.ThumbnailHeight
			graphics.color = Color.getHSBColor((sheet * 16 + index) / 40f, .5f, .7f)
			graphics.fillRect(x, y, FakeLibraryData.ThumbnailWidth, FakeLibraryData.ThumbnailHeight)
			graphics.color = Color.WHITE
			graphics.drawString("${sheet * 16 + index}", x + 20, y + 30)
		}
	}

	private fun HttpUrl.id(name: String) = queryParameter(name)?.let(UUID::fromString)

	private companion object {
		const val NoContent = 204
		const val Unauthorized = 401
		const val Forbidden = 403
		const val NotModified = 304
		const val NotFound = 404

		/** When the picture for the sign-in page was drawn. */
		const val SplashscreenTime = "Thu, 31 Dec 2026 15:10:37 GMT"
		const val ServerError = 500
		const val ImageWidth = 96
		const val ImageHeight = 54
		const val PartialContent = 206
		const val TicksPerSecond = 10_000_000L

		/** Samples, and with these files also bytes, per second. */
		const val SampleRate = 8_000
		const val WavHeader = 44
	}
}
