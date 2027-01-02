package app.crackflix.tv.browse

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.FocusedDetails
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.model.RowStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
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

/** The items of a row and how many there are in total. */
class RowItems(val items: List<BaseItemDto>, val total: Int = items.size)

/** A row of a [RowList]. */
class BrowseRow(
	val id: String,
	val title: String,
	val style: RowStyle = RowStyle.Poster,
	/** What stands beside the title for this many items: "48 movies". */
	val detail: (total: Int) -> String? = { null },
	val card: (BaseItemDto) -> MediaCard,
	/** Loads up to `limit` items, of which the first is number `start`. */
	val load: suspend (start: Int, limit: Int) -> RowItems,
)

/** A part of a [RowList] that arrives at once. */
sealed interface RowGroup {
	/** A row that is always there, unless it is empty. */
	class Known(val row: BrowseRow) : RowGroup

	/** Rows that only the server knows. It can choose others each time, so those it named first stay for as long as the page does. */
	class Unknown(val load: suspend () -> List<BrowseRow>) : RowGroup
}

/** A page of rows with something to watch next. */
class RowList(
	private val scope: CoroutineScope,
	private val strings: Strings,
	private val groups: List<RowGroup>,
	private val details: suspend (BaseItemDto) -> Reflection?,
) : BrowseSource {
	private class Loaded(val row: BrowseRow, val content: RowItems)

	/** The rows of each group, null while they have not loaded. */
	private var loaded: List<List<Loaded>?> = groups.map { null }
	private var items = emptyMap<String, BaseItemDto>()

	/** Rows that are loading the items after those they show. */
	private val growing = HashSet<String>()

	private val _listing = MutableStateFlow(BrowseListing(BrowseContent.Rows(groups.mapNotNull { it.placeholder() })))
	override val listing: StateFlow<BrowseListing> = _listing.asStateFlow()

	private val focused = FocusedDetails(scope) { id -> items[id]?.let { details(it) }?.let { emit(it) } }

	init {
		focused.details.onEach { details -> _listing.update { it.copy(details = details) } }.launchIn(scope)
	}

	override suspend fun load(): Failure? {
		val isFirst = loaded.all { it == null }
		val results = arrayOfNulls<Result<List<Loaded>>>(groups.size)
		coroutineScope {
			groups.forEachIndexed { index, group ->
				launch {
					results[index] = attempt(group, loaded[index].orEmpty())
					if (isFirst) showProgress(results)
				}
			}
		}

		val failure = results.firstNotNullOfOrNull { it?.exceptionOrNull() }?.let(Failure::of)
		if (failure != null && results.none { it?.isSuccess == true }) {
			if (isFirst) _listing.update { it.copy(content = failure.toContent(strings)) }
			return failure
		}
		// What could not be loaded stays as it was.
		loaded = results.mapIndexed { index, result -> result?.getOrNull() ?: loaded[index].orEmpty() }
		publish()
		focused.refresh()
		return failure
	}

	override fun itemOf(id: String): BaseItemDto? = items[id]

	override fun onFocus(id: String) = focused.onFocus(id)

	override fun onRowEnd(row: MediaRow) {
		val current = find(row.id) ?: return
		val count = current.content.items.size
		if (count >= current.content.total || !growing.add(row.id)) return
		scope.launch {
			try {
				val next = current.row.load(count, LibraryRepository.RowLimit)
				val longer = Loaded(current.row, RowItems(current.content.items + next.items, next.total))
				loaded = loaded.map { rows -> rows?.map { if (it === current) longer else it } }
				publish()
			} catch (error: ApiClientException) {
				Timber.w(error, "Unable to load more of the row ${row.id}")
			} finally {
				growing -= row.id
			}
		}
	}

	private suspend fun attempt(group: RowGroup, shown: List<Loaded>): Result<List<Loaded>> = try {
		val rows = when (group) {
			is RowGroup.Known -> listOf(group.row)
			is RowGroup.Unknown -> shown.map { it.row }.ifEmpty { group.load() }
		}
		// At least what is shown already, so the card that has focus is still there afterwards.
		Result.success(rows.map { row -> Loaded(row, row.load(0, maxOf(find(row.id)?.content?.items?.size ?: 0, LibraryRepository.RowLimit))) })
	} catch (error: ApiClientException) {
		Timber.w(error, "Unable to load a row")
		Result.failure(error)
	}

	private fun find(row: String) = loaded.firstNotNullOfOrNull { rows -> rows?.find { it.row.id == row } }

	/** The first time, rows appear from the top down as they arrive, so focus starts on the first one. */
	private fun showProgress(results: Array<Result<List<Loaded>>?>) {
		val answered = results.takeWhile { it != null }
		loaded = answered.map { it?.getOrNull().orEmpty() } + groups.drop(answered.size).map { null }
		publish()
	}

	private fun publish() {
		items = loaded.flatMap { it.orEmpty() }.flatMap { it.content.items }.associateBy { it.id.toString() }
		val rows = groups.zip(loaded) { group, rows ->
			rows?.filter { it.content.items.isNotEmpty() }?.map(::toMediaRow) ?: listOfNotNull(group.placeholder())
		}
		_listing.update { it.copy(content = BrowseContent.Rows(rows.flatten())) }
	}

	private fun toMediaRow(loaded: Loaded) = with(loaded) {
		MediaRow(row.id, row.title, row.detail(content.total), row.style, content.items.distinctBy { it.id }.map(row.card))
	}

	private fun RowGroup.placeholder() = (this as? RowGroup.Known)?.run { MediaRow(row.id, row.title, style = row.style, isLoading = true) }
}
