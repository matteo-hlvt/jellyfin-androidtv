package app.crackflix.tv.browse

import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.PageLoader
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.profile.ProfilePreferences
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.Choice
import app.crackflix.tv.ui.browse.ChoiceGroup
import app.crackflix.tv.ui.browse.FilterControl
import app.crackflix.tv.ui.browse.SortControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import org.jellyfin.androidtv.R

/**
 * The tabs of a browse page. Each has content of its own, which stays loaded for as long as the page is open. Use it on the main
 * thread.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class BrowseTabs<T : Any>(
	private val scope: CoroutineScope,
	private val loaders: PageLoaderFactory,
	private val preferences: ListPreferences,
	private val strings: Strings,
	first: T,
	private val sourceOf: (T) -> BrowseSource,
) {
	private inner class Tab(val source: BrowseSource) {
		val loader: PageLoader = loaders.create(scope, ::load)
		var failure: Failure? = null
			private set

		private suspend fun load() {
			failure = source.load()
			if (failure != null) loader.invalidate()
		}
	}

	private val tabs = HashMap<T, Tab>()
	private val selection = MutableStateFlow(first)
	private var isVisible = false

	/** The selected tab together with its content, so both change at once. */
	val content: Flow<Pair<T, BrowseListing>> = selection.flatMapLatest { tab ->
		val source = tabOf(tab).source
		combine(source.listing, preferences.postersPerRow) { listing, count ->
			tab to if (source.hasPosters) listing.copy(view = posterChoice(strings, count)) else listing
		}
	}

	val source: BrowseSource get() = current.source

	/** Whether the profile has to sign in again before anything can be loaded. */
	val isSignedOut: Boolean get() = current.failure == Failure.SignedOut

	private val current: Tab get() = tabOf(selection.value)

	fun select(tab: T) {
		if (tab == selection.value) return
		current.loader.onHide()
		selection.value = tab
		if (isVisible) current.loader.onShow()
	}

	fun onShow() {
		isVisible = true
		current.loader.onShow()
	}

	fun onHide() {
		isVisible = false
		current.loader.onHide()
	}

	fun reload() = current.loader.reload()

	fun onSort(sort: SortControl) {
		if (current.source.onSort(sort)) reload()
	}

	fun onFilter(filter: FilterControl) {
		if (current.source.onFilter(filter)) reload()
	}

	fun onView(group: String, choice: String) {
		if (group == PosterChoice) preferences.setPostersPerRow(choice.toInt())
	}

	private fun tabOf(tab: T) = tabs.getOrPut(tab) { Tab(sourceOf(tab)) }
}

/** Name of the choice that [posterChoice] offers. */
internal const val PosterChoice = "posters"

/** Lets the profile choose how many posters fit in a row. There are [count] now. */
internal fun posterChoice(strings: Strings, count: Int) = listOf(
	ChoiceGroup(
		PosterChoice,
		strings[R.string.crackflix_view_posters],
		ProfilePreferences.PostersPerRow.map { Choice("$it", "$it") },
		selected = setOf("$count"),
	),
)
