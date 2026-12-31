package app.crackflix.tv.ui.model

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.theme.ChipTone

/** A titled item in a row or grid. Every string is ready to display. */
@Immutable
data class MediaCard(
	/** Stable id. Focus memory and list diffing depend on it. */
	val id: String,
	val title: String,
	/** The small line under the title: a year, "S04 E09 · 18m left" or a role. */
	val meta: String? = null,
	val art: Art = Art(seed = title),
	/** Watched fraction, 0 to 1. Null or 0 hides the bar. */
	val progress: Float? = null,
	val watched: Boolean = false,
	val favorite: Boolean = false,
	/** Unwatched episodes of a series. */
	val unwatchedCount: Int? = null,
	/** Movie or TV show label, for lists that mix both. */
	val type: MediaType? = null,
	/** Availability or request state from Seerr. */
	val status: RequestStatus? = null,
	/** Shows the play disc on landscape cards while focused. */
	val playable: Boolean = false,
	/** What the hero or detail pill shows while this card is focused. */
	val reflection: Reflection? = null,
)

enum class MediaType { Movie, Series }

/** Where a title stands between Seerr and the library. */
enum class RequestStatus {
	/** The state could not be determined. Never offer a request for it. */
	Unknown,
	NotInLibrary,
	Requested,
	Approved,
	Downloading,
	PartiallyAvailable,
	Available,
	Declined,
	Failed,
}

/** Details of the focused item, mirrored in the Home hero and in the pill of the library screens. */
@Immutable
data class Reflection(
	val id: String,
	val title: String,
	/** Short facts, shown with dots in between: "2024", "R", "1h 58m". */
	val facts: List<String> = emptyList(),
	val chips: List<MetaChip> = emptyList(),
	val overview: String? = null,
	/** Thumbnail in the pill. */
	val art: Art? = null,
	val artShape: ThumbShape = ThumbShape.Poster,
	/** Transparent title artwork for the hero. */
	val logo: Art? = null,
	/** Full-screen picture behind the hero. */
	val backdrop: Art? = null,
	/** Label above the hero title, such as "NEW SEASON". */
	val badge: String? = null,
)

enum class ThumbShape { Poster, Landscape, Circle }

/** One chip in a row of facts about an item. */
@Immutable
sealed interface MetaChip {
	/** Community rating out of ten. */
	data class Stars(val value: String) : MetaChip

	/** TMDB score as a percentage, "81%". */
	data class Tmdb(val value: String) : MetaChip

	/** Critics' score as a percentage, "94%". */
	data class Critics(val value: String) : MetaChip

	/** A plain or tinted label: resolution, audio format, watched state. */
	data class Label(
		val text: String,
		val tone: ChipTone = ChipTone.Neutral,
		/** Shown before the text of a tinted label. */
		val icon: CrackflixIcon? = null,
	) : MetaChip

	/** Where the title stands between Seerr and the library. */
	data class Status(val status: RequestStatus) : MetaChip

	companion object {
		fun video(text: String) = Label(text, ChipTone.Cyan)
		fun audio(text: String) = Label(text, ChipTone.Violet)
		fun state(text: String) = Label(text, ChipTone.Green)
	}
}

/** Shape and size of the cards in a row. */
enum class RowStyle { Poster, Landscape, Episode, Cast }

/** A titled row of cards. */
@Immutable
data class MediaRow(
	val id: String,
	val title: String,
	/** Count or source beside the title: "6 ITEMS", "FROM YOUR LIBRARY". */
	val detail: String? = null,
	val style: RowStyle = RowStyle.Poster,
	val cards: List<MediaCard> = emptyList(),
	/** Shows striped placeholders after the resolved cards. */
	val isLoading: Boolean = false,
)

/** A message that takes the place of content: nothing here yet, offline, or something failed. */
@Immutable
data class Notice(
	val kind: NoticeKind,
	val title: String,
	val message: String? = null,
	/** Label of the recovery button. Without it the notice cannot be focused. */
	val action: String? = null,
)

enum class NoticeKind { Empty, Offline, Error, Locked, NoResults }
