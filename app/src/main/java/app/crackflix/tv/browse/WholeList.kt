package app.crackflix.tv.browse

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.LibraryItems
import app.crackflix.tv.ui.browse.SortControl
import app.crackflix.tv.ui.component.TileCard
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.Reflection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto
import timber.log.Timber

/** A list that the server returns as a whole and by name, such as genres or people. It is short enough to turn around here. */
abstract class WholeList(
	private val strings: Strings,
	private val preferences: ListPreferences,
	/** Name of the list in what a profile remembers. */
	private val key: String,
	private val loadItems: suspend () -> List<BaseItemDto>,
) : BrowseSource {
	private var sorting = preferences.sortingOf(key)?.let { Sorting.of(it, ListOrder.NameOnly) } ?: Sorting(ListOrder.Name)

	/** By name, A first. Null until the server has answered. */
	private var items: List<BaseItemDto>? = null

	/** The items in the order they are shown in. */
	protected val shown: List<BaseItemDto> get() = items.orEmpty().let { if (sorting.isDescending) it.asReversed() else it }

	protected val mutableListing = MutableStateFlow(BrowseListing(sort = control()))
	final override val listing: StateFlow<BrowseListing> = mutableListing.asStateFlow()

	protected abstract fun contentOf(items: List<BaseItemDto>): BrowseContent

	/** What the bottom line says about the list, which is sorted by [order]. */
	protected abstract fun describe(order: String): String

	override suspend fun load(): Failure? = try {
		items = loadItems().distinctBy { it.id }
		publish()
		null
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to load $key")
		Failure.of(error).also { failure ->
			if (items == null) mutableListing.update { it.copy(content = failure.toContent(strings)) }
		}
	}

	override fun itemOf(id: String): BaseItemDto? = items?.find { it.id.toString() == id }

	override fun onSort(sort: SortControl): Boolean {
		sorting = Sorting.of(sort) ?: return false
		preferences.setSorting(key, sorting.key)
		publish()
		return false
	}

	protected fun publish() = mutableListing.update { listing ->
		listing.copy(
			content = if (items == null) listing.content else contentOf(shown),
			sort = control(),
			legend = describe(sorting.describe(strings)).takeIf { items != null },
		)
	}

	private fun control() = ListOrder.NameOnly.control(sorting, strings)
}

/**
 * Genres, studios or collections.
 *
 * @param tile what a tile shows. The artwork is that of [sampleArt] as soon as it is there.
 * @param sampleArt finds artwork for a tile that has none of its own once it comes on screen. It gets the artwork that other tiles
 * show already.
 */
class GroupList(
	private val scope: CoroutineScope,
	strings: Strings,
	preferences: ListPreferences,
	key: String,
	loadItems: suspend () -> List<BaseItemDto>,
	private val tile: (BaseItemDto) -> TileCard,
	private val legend: (count: Int, order: String) -> String,
	private val sampleArt: (suspend (item: BaseItemDto, used: Set<String>) -> List<Art>)? = null,
) : WholeList(strings, preferences, key, loadItems) {
	/** Artwork by the id of its tile. Empty while it is loading. */
	private val samples = HashMap<String, List<Art>>()

	override fun contentOf(items: List<BaseItemDto>) = BrowseContent.Tiles(
		items.map { item ->
			val card = tile(item)
			samples[card.id]?.takeIf { it.isNotEmpty() }?.let { card.copy(art = it) } ?: card
		},
	)

	override fun describe(order: String) = legend(shown.size, order)

	override fun onShow(range: IntRange) {
		val sampleArt = sampleArt ?: return
		shown.filterIndexed { index, item -> index in range && item.id.toString() !in samples }.forEach { item ->
			val id = item.id.toString()
			samples[id] = emptyList()
			scope.launch {
				try {
					samples[id] = sampleArt(item, samples.values.flatMapTo(HashSet()) { art -> art.mapNotNull { it.url } })
					publish()
				} catch (error: ApiClientException) {
					Timber.w(error, "Unable to load the artwork of a tile")
					// Tried again when the tile comes back on screen.
					samples -= id
				}
			}
		}
	}
}

/** Cards of a list without pages, such as people. */
class CardList(
	scope: CoroutineScope,
	strings: Strings,
	preferences: ListPreferences,
	key: String,
	loadItems: suspend () -> List<BaseItemDto>,
	private val legend: (order: String) -> String,
	details: suspend (BaseItemDto) -> Reflection?,
	private val card: (BaseItemDto) -> MediaCard,
) : WholeList(strings, preferences, key, loadItems) {
	private val focused = FocusedDetails(scope) { id -> itemOf(id)?.let { details(it) }?.let { emit(it) } }

	init {
		focused.details.onEach { details -> mutableListing.update { it.copy(details = details) } }.launchIn(scope)
	}

	override suspend fun load(): Failure? = super.load().also { if (it == null) focused.refresh() }

	override fun onFocus(id: String) = focused.onFocus(id)

	override fun contentOf(items: List<BaseItemDto>) = BrowseContent.Items(LibraryItems(items.map(card)))

	override fun describe(order: String) = legend(order)
}
