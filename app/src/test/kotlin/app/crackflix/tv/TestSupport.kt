package app.crackflix.tv

import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.text.Strings
import kotlinx.coroutines.flow.MutableSharedFlow
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.client.exception.TimeoutException
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.jellyfin.sdk.model.ClientInfo
import org.jellyfin.sdk.model.DeviceInfo
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemDtoQueryResult
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType
import org.jellyfin.sdk.model.api.MediaType
import org.jellyfin.sdk.model.api.UserItemDataDto
import org.jellyfin.sdk.model.api.request.GetItemsRequest
import org.w3c.dom.Element
import java.io.File
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import java.util.UUID
import javax.xml.parsers.DocumentBuilderFactory

/** The English text of the app, read from the resource files. */
object TestStrings : Strings {
	private val names = listOf(R.string::class.java, R.plurals::class.java)
		.flatMap { it.fields.toList() }
		.associate { it.getInt(null) to it.name }

	private val resources = File("src/main/res/values").listFiles { file -> file.name.startsWith("strings") }!!.flatMap { file ->
		val root = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file).documentElement
		(0 until root.childNodes.length).mapNotNull { root.childNodes.item(it) as? Element }
	}
	private val texts = resources.filter { it.tagName == "string" }.associate { it.getAttribute("name") to it.textContent }
	private val plurals = resources.filter { it.tagName == "plurals" }.associate { plural ->
		val items = plural.getElementsByTagName("item")
		plural.getAttribute("name") to
			(0 until items.length).map { items.item(it) as Element }.associate { it.getAttribute("quantity") to it.textContent }
	}

	override fun get(id: Int, vararg args: Any): String = texts.getValue(names.getValue(id)).format(args)

	override fun quantity(id: Int, count: Int): String {
		val forms = plurals.getValue(names.getValue(id))
		return (forms[if (count == 1) "one" else "other"] ?: forms.getValue("other")).format(arrayOf(count))
	}

	private fun String.format(args: Array<out Any>) = if (args.isEmpty()) this else format(Locale.ROOT, *args)
}

/** A clock that only moves when it is told to. */
class TestClock(private var now: Instant = Instant.parse("2026-05-23T19:50:00Z")) : Clock() {
	fun advance(duration: Duration) {
		now += duration
	}

	override fun instant(): Instant = now
	override fun getZone(): ZoneId = ZoneOffset.UTC
	override fun withZone(zone: ZoneId): Clock = this
}

/** A client that builds addresses and, when something listens on [baseUrl], sends requests. */
fun testApi(baseUrl: String = "https://jellyfin.test", accessToken: String? = null): ApiClient {
	val factory = OkHttpFactory()
	return factory.create(baseUrl, accessToken, ClientInfo("Test", "1"), DeviceInfo("test", "Test"), HttpClientOptions(), factory)
}

fun id(number: Int): UUID = UUID(0, number.toLong())

fun item(
	number: Int,
	type: BaseItemKind,
	name: String = "$type $number",
	collectionType: CollectionType? = null,
	userData: UserItemDataDto? = null,
) = BaseItemDto(
	id = id(number),
	type = type,
	name = name,
	collectionType = collectionType,
	userData = userData,
	mediaType = MediaType.UNKNOWN,
)

fun episode(number: Int, series: Int, season: Int, episode: Int, name: String = "Episode $episode", userData: UserItemDataDto? = null) =
	item(number, BaseItemKind.EPISODE, name, userData = userData).copy(
		seriesId = id(series),
		seriesName = "Series $series",
		parentIndexNumber = season,
		indexNumber = episode,
		mediaType = MediaType.VIDEO,
	)

fun userData(position: Long = 0, played: Boolean = false, favorite: Boolean = false, unplayed: Int? = null) = UserItemDataDto(
	playbackPositionTicks = position,
	playCount = 0,
	isFavorite = favorite,
	played = played,
	unplayedItemCount = unplayed,
	key = "",
	itemId = id(0),
)

const val TicksPerMinute = 600_000_000L

/** Answers from memory. Every function can be replaced, for example by one that throws [Offline]. */
open class FakeLibrary : LibraryRepository {
	override val changes = MutableSharedFlow<Unit>()

	/** The calls in the order they came in. */
	val calls = mutableListOf<String>()

	var onViews: suspend () -> List<BaseItemDto> = { emptyList() }
	var onResume: suspend (MediaType) -> List<BaseItemDto> = { emptyList() }
	var onNextUp: suspend (UUID?) -> List<BaseItemDto> = { emptyList() }
	var onLatest: suspend (UUID) -> List<BaseItemDto> = { emptyList() }
	var onItem: suspend (UUID) -> BaseItemDto = { throw offline() }
	var onItems: suspend (GetItemsRequest) -> List<BaseItemDto> = { emptyList() }

	override suspend fun views() = call("views") { onViews() }
	override suspend fun resume(mediaType: MediaType, kinds: Collection<BaseItemKind>?, limit: Int) =
		call("resume ${mediaType.name}") { onResume(mediaType) }

	override suspend fun nextUp(series: UUID?, limit: Int) = call("nextUp") { onNextUp(series) }
	override suspend fun latest(library: UUID, limit: Int) = call("latest $library") { onLatest(library) }
	override suspend fun recordings(limit: Int) = call("recordings") { emptyList<BaseItemDto>() }
	override suspend fun onNow(limit: Int) = call("onNow") { emptyList<BaseItemDto>() }
	override suspend fun item(id: UUID) = call("item $id") { onItem(id) }
	override suspend fun items(request: GetItemsRequest) = call("items") {
		val items = onItems(request)
		BaseItemDtoQueryResult(items = items, totalRecordCount = items.size, startIndex = request.startIndex ?: 0)
	}

	private suspend fun <T> call(name: String, block: suspend () -> T): T {
		calls += name
		return block()
	}
}

/** What the SDK throws when the server cannot be reached. */
fun offline() = TimeoutException("No route to host")
