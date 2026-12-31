package app.crackflix.tv.requests.title

import app.crackflix.tv.seerr.Page
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.SeerrTitle
import app.crackflix.tv.seerr.TitleKey

/**
 * A row of titles that grows while somebody looks through it. TMDB repeats titles between pages, and each of them is shown once.
 *
 * @param self the title the row belongs to.
 */
internal class RelatedTitles(private val self: TitleKey, private val read: suspend (page: Int) -> SeerrResult<Page<SeerrTitle>>) {
	private var titles = emptyList<SeerrTitle>()
	private var lastPage = 0
	private var hasNext = true
	private var isLoading = false

	/** Reads the first page, again if need be. Titles that are there already stay where they are. */
	suspend fun load(): SeerrResult<List<SeerrTitle>> = read(1).map { page ->
		val fresh = page.items.associateBy { it.key }
		add(page.items, titles.map { fresh[it.key] ?: it })
		if (lastPage == 0) moveTo(page)
		titles
	}

	/** Reads on. Null if there is nothing more, or it is on its way. */
	suspend fun more(): List<SeerrTitle>? {
		if (isLoading || lastPage == 0) return null
		isLoading = true
		try {
			val before = titles.size
			// A page can consist of repetitions only.
			while (hasNext && titles.size == before) {
				val page = (read(lastPage + 1) as? SeerrResult.Success)?.value ?: return null
				add(page.items, titles)
				moveTo(page)
			}
			return titles.takeIf { it.size > before }
		} finally {
			isLoading = false
		}
	}

	private fun add(new: List<SeerrTitle>, before: List<SeerrTitle>) {
		titles = (before + new).filter { it.key != self }.distinctBy { it.key }
	}

	private fun moveTo(page: Page<SeerrTitle>) {
		lastPage = page.page
		hasNext = page.hasNext && page.page < MaxPages && page.items.isNotEmpty()
	}

	private inline fun <T, R> SeerrResult<T>.map(change: (T) -> R): SeerrResult<R> = when (this) {
		is SeerrResult.Success -> SeerrResult.Success(change(value))
		is SeerrResult.Failure -> this
	}

	private companion object {
		/** TMDB does not deliver more, whatever its totals say. */
		const val MaxPages = 500
	}
}
