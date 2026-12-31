package app.crackflix.tv.ui.model

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.theme.ChipTone

/** The heading of a detail page: artwork, facts and description of one title. */
@Immutable
data class TitleInfo(
	val title: String,
	/** Transparent title artwork. The title is shown as text without it. */
	val logo: Art? = null,
	val poster: Art? = null,
	val backdrop: Art? = null,
	val facts: List<String> = emptyList(),
	val chips: List<MetaChip> = emptyList(),
	val tagline: String? = null,
	val overview: String? = null,
)

/** One button in the action row of a detail page. */
@Immutable
data class DetailAction(
	val id: String,
	/** Button text, or what TalkBack says for a button that only shows an icon. */
	val label: String,
	val icon: CrackflixIcon? = null,
	val style: Style = Style.Icon,
	/** Tint that shows the state of the action is on, such as a favorite. */
	val active: ChipTone? = null,
	val enabled: Boolean = true,
	val isIconFilled: Boolean = false,
) {
	enum class Style { Primary, Secondary, Icon }
}

/** A label with its value, for the panels on detail pages. */
@Immutable
data class Fact(val label: String, val value: String, val icon: CrackflixIcon? = null)

/** The file that will play, as the panel on movie and episode pages shows it. */
@Immutable
data class VersionInfo(
	/** "2160p Remux" */
	val name: String,
	/** "HEVC 10-BIT · HDR10 · 48.2 GB" */
	val format: String? = null,
	/** Whether the file plays as it is: "DIRECT PLAY". */
	val playMethod: String? = null,
	val playMethodTone: ChipTone = ChipTone.Green,
	val facts: List<Fact> = emptyList(),
	/** Text of the button that opens the version picker. Null when this is the only version. */
	val others: String? = null,
)

/** A tab above the episodes of a series, with the episodes it leads to. */
@Immutable
data class Season(
	val id: String,
	/** "Season 4", "Specials" */
	val label: String,
	/** Episodes in the order they are shown. Null while they load, which happens when the season is first opened. */
	val episodes: List<EpisodeCard>? = null,
	/** Total number of episodes, which may be known before [episodes] are. */
	val episodeCount: Int? = episodes?.size,
	val unwatchedCount: Int? = null,
	/** The episode to continue with. Focus lands on it when the season is opened for the first time. */
	val nextEpisode: String? = null,
	/** Takes the place of the episodes when they failed to load or there are none. */
	val notice: Notice? = null,
)

/** One episode in the strip of a season. */
@Immutable
data class EpisodeCard(
	val id: String,
	val title: String,
	/** Label in the corner of the picture: "E09". */
	val number: String? = null,
	/** Beside the title: the length, or the air date of an episode that is still to come. */
	val detail: String? = null,
	val overview: String? = null,
	val art: Art = Art(seed = title),
	/** Watched fraction, 0 to 1. */
	val progress: Float? = null,
	val watched: Boolean = false,
	/** Whether select plays this episode, which shows a play mark while it is focused. */
	val playable: Boolean = false,
	/** Dims an episode that has not aired yet or is missing from the library. */
	val unavailable: Boolean = false,
)
