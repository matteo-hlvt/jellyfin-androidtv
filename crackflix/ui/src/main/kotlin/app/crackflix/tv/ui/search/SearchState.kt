package app.crackflix.tv.ui.search

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Notice

/** Everything a search page shows. */
@Immutable
data class SearchState(
	/**
	 * The text in the field. The screen edits it and reports every change; set it to something else to replace the text, for
	 * example with what voice search understood.
	 */
	val query: String = "",
	/** Earlier searches, the latest first. The block is left out while there are none. */
	val recent: List<String> = emptyList(),
	val voice: VoiceSearch = VoiceSearch.Unavailable,
	/** Rows to pick from while the field is empty. Without them the page shows a quiet hint. */
	val suggestions: List<MediaRow> = emptyList(),
	val content: SearchContent = SearchContent.Idle,
	/**
	 * Whether an answer for [query] is on its way, including the short wait before the request is sent. Leave the previous
	 * [content] in place meanwhile: it stays on the page until the new results arrive.
	 */
	val isSearching: Boolean = false,
)

/** Whether the microphone can be used. */
enum class VoiceSearch {
	/** There is no speech recognition on this device. The control is left out. */
	Unavailable,
	Ready,
	Listening,
}

/** What the results side of a search page holds. */
@Immutable
sealed interface SearchContent {
	/** Nothing has been searched for yet. */
	data object Idle : SearchContent

	/** The answer for [query]. The page says so when nothing in it can be shown. */
	data class Results(
		val query: String,
		val top: TopResult? = null,
		/** Rows without cards are left out, unless they are loading or have a notice. */
		val rows: List<MediaRow> = emptyList(),
		/** By row id: takes the place of the cards of a row whose source failed, while the other rows keep working. */
		val notices: Map<String, Notice> = emptyMap(),
	) : SearchContent

	data object Offline : SearchContent

	/** The search failed. [message] replaces the general explanation. */
	data class Failed(val message: String? = null) : SearchContent

	/** Searching is not possible until something else is settled, such as signing in to Seerr. */
	data class Blocked(val notice: Notice) : SearchContent
}

/** The best match, shown large above the rows. */
@Immutable
data class TopResult(
	/** Poster with its badges, and the title. */
	val card: MediaCard,
	/** Beside the heading: "98% match · Movies library". */
	val caption: String? = null,
	/** "2026", "R", "2h 08m", "Drama · Western" */
	val facts: List<String> = emptyList(),
	val chips: List<MetaChip> = emptyList(),
	val overview: String? = null,
	val actions: List<DetailAction> = emptyList(),
)

/** What the user can do on a search page. */
@Immutable
class SearchActions(
	/** The text changed: typed, deleted, cleared or taken from the recent searches. Put it in [SearchState.query] right away. */
	val onQueryChange: (String) -> Unit = {},
	/** Starts listening, or stops while it is listening. */
	val onVoice: () -> Unit = {},
	val onClearRecent: () -> Unit = {},
	/** Select on a card in a row of results or suggestions. */
	val onSelect: (MediaRow, MediaCard) -> Unit = { _, _ -> },
	/** One of [TopResult.actions] was chosen. */
	val onTopAction: (TopResult, action: String) -> Unit = { _, _ -> },
	/** Focus comes close to the last card of a row, so more can be loaded. */
	val onEndReached: (MediaRow) -> Unit = {},
	/** The button of the notice that replaces all results: try again, or whatever [SearchContent.Blocked] offers. */
	val onNotice: () -> Unit = {},
	/** The button of a notice in [SearchContent.Results.notices]. */
	val onRowNotice: (MediaRow) -> Unit = {},
)
