package app.crackflix.tv.ui.player

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Notice

/** Everything the player shows on top of the video, except what changes with every tick: see [PlayerTimeline]. */
@Immutable
data class PlayerState(
	/** Title of the movie or episode. */
	val title: String,
	/** Below the title: "S04 E09". */
	val subtitle: String? = null,
	/** Logo of the movie or series. */
	val logo: Art? = null,
	/** Dimmed picture behind the loading screen. */
	val backdrop: Art? = null,
	/** Video, audio and play method. */
	val chips: List<MetaChip.Label> = emptyList(),
	val status: PlayerStatus = PlayerStatus.Ready,
	/** Whether playback is paused. Only meaningful while the video can be shown. */
	val isPaused: Boolean = false,
	/** False for streams that have no range to seek in. */
	val canSeek: Boolean = true,
	val hasPrevious: Boolean = false,
	val hasNext: Boolean = false,
	/** Where chapters start, in milliseconds. Drawn as marks on the scrubber. */
	val chapterMarks: List<Long> = emptyList(),
	/** Rows of the settings panel. They are shown in the order of [PlayerSetting]. */
	val settings: List<PlayerSettingRow> = emptyList(),
	/** The part that can be skipped, for as long as playback is inside it. */
	val segment: PlayerSegment? = null,
	/** Set once the next episode should be offered. It is also what the end of playback offers. */
	val upNext: UpNext? = null,
	/** Shows the statistics panel. Null hides it. */
	val stats: PlayerStats? = null,
	/** Replaces the controls when playback failed. Its action is the label of the retry button. */
	val failure: Notice? = null,
	/** Asks whether somebody is still watching. Playback is expected to be paused by then. */
	val isAskingToContinue: Boolean = false,
	/** Milliseconds without input after which the controls hide. Null keeps them, which TalkBack needs. */
	val controlsTimeout: Long? = 5_000,
	/** What one press of the skip buttons, or of a direction while the controls are hidden, moves back and forward. */
	val seekBack: Long = 10_000,
	val seekForward: Long = 10_000,
) {
	/** Whether there is a video to control, as opposed to a loading, error or end screen. */
	internal val isPlayable: Boolean
		get() = failure == null && (status == PlayerStatus.Ready || status == PlayerStatus.Buffering)

	internal fun setting(setting: PlayerSetting): PlayerSettingRow? = settings.find { it.setting == setting && it.enabled }
}

enum class PlayerStatus {
	/** Nothing can be shown yet. */
	Loading,

	/** Playback stalled, or is catching up after a seek. */
	Buffering,
	Ready,

	/** Playback reached the end and nothing follows by itself. */
	Ended,
}

/**
 * The values that change while playing, in milliseconds. They must read snapshot state: only the scrubber and the times read them,
 * so a tick never recomposes the rest of the overlay.
 */
@Stable
class PlayerTimeline(
	val position: () -> Long,
	/** Null while it is unknown. */
	val duration: () -> Long?,
	/** The position up to which the video is buffered. */
	val buffered: () -> Long = { 0 },
	/** Seconds until the next episode starts by itself, or null when it does not. */
	val upNextIn: () -> Int? = { null },
	/**
	 * The preview picture at a position, or null while it loads. Reading snapshot state here updates the picture once it arrives.
	 * Without a provider the scrubber shows the time instead.
	 */
	val thumbnail: ((position: Long) -> SeekThumbnail?)? = null,
)

/** A preview picture, or its part of a sheet with many of them. */
@Immutable
data class SeekThumbnail(
	val sheet: ImageBitmap,
	val offset: IntOffset = IntOffset.Zero,
	val size: IntSize = IntSize(sheet.width, sheet.height),
)

/** A part of the video that can be skipped. */
@Immutable
data class PlayerSegment(
	/** Identifies the segment, so one that was dismissed stays away. */
	val id: String,
	val kind: SegmentKind,
)

enum class SegmentKind(@get:StringRes internal val label: Int) {
	Intro(R.string.crackflix_player_skip_intro),
	Recap(R.string.crackflix_player_skip_recap),
	Credits(R.string.crackflix_player_skip_credits),
	Preview(R.string.crackflix_player_skip_preview),
	Commercial(R.string.crackflix_player_skip_commercial),
}

/** The episode that follows. */
@Immutable
data class UpNext(
	val id: String,
	val title: String,
	/** "E10" */
	val number: String? = null,
	val overview: String? = null,
	/** Null leaves the picture out. */
	val art: Art? = Art(seed = title),
)

/** Technical details of the current playback. */
@Immutable
data class PlayerStats(
	/** Shown two to a line. */
	val facts: List<Fact>,
	val tracks: List<TrackStats> = emptyList(),
)

@Immutable
data class TrackStats(
	/** "VIDEO", "AUDIO", "TEXT" */
	val type: String,
	val codec: String,
	/** "res=3840x2160" */
	val labels: String? = null,
	val selected: Boolean = false,
)

/** What the settings panel can offer, in the order it does. */
enum class PlayerSetting(
	internal val icon: CrackflixIcon,
	@get:StringRes internal val label: Int,
	@get:StringRes internal val detail: Int? = null,
) {
	Subtitles(CrackflixIcons.Captions, R.string.crackflix_player_subtitles),
	Audio(CrackflixIcons.Volume2, R.string.crackflix_player_audio),
	Quality(CrackflixIcons.Gauge, R.string.crackflix_player_quality),
	Speed(CrackflixIcons.Timer, R.string.crackflix_player_speed),
	Zoom(CrackflixIcons.Proportions, R.string.crackflix_player_zoom),
	SubtitleDelay(CrackflixIcons.Subtitles, R.string.crackflix_player_subtitle_delay),
	AudioDelay(CrackflixIcons.AudioLines, R.string.crackflix_player_audio_delay),
	SubtitleDownload(CrackflixIcons.Download, R.string.crackflix_player_download, R.string.crackflix_player_download_detail),
	Stats(CrackflixIcons.Activity, R.string.crackflix_player_stats, R.string.crackflix_player_stats_detail),
	Chapters(CrackflixIcons.ListVideo, R.string.crackflix_player_chapters),
}

/** One row of the settings panel. */
@Immutable
data class PlayerSettingRow(
	val setting: PlayerSetting,
	val control: SettingControl,
	/** The current value: "English SDH", "Original", "+250 ms". */
	val value: String? = null,
	val enabled: Boolean = true,
)

/** How a setting is changed. */
@Immutable
sealed interface SettingControl {
	/** A list in a panel of its own. */
	data class Choices(
		val options: List<Option> = emptyList(),
		/** Carries the check mark. */
		val selected: String? = null,
		/** Shows placeholders instead of the options. */
		val isLoading: Boolean = false,
		/** Takes the place of the options. Its action loads them again. */
		val notice: Notice? = null,
	) : SettingControl

	/** A value that Left and Right change in place. Select resets it. */
	data class Stepper(val canDecrease: Boolean = true, val canIncrease: Boolean = true) : SettingControl

	data class Switch(val checked: Boolean) : SettingControl
}

/** What the user can do in the player. */
@Immutable
class PlayerActions(
	val onPlay: () -> Unit = {},
	val onPause: () -> Unit = {},
	/** Seeks to a position in milliseconds. Called once per seek, when the key is released. */
	val onSeek: (Long) -> Unit = {},
	val onPrevious: () -> Unit = {},
	val onNext: () -> Unit = {},
	/** The stop key of the remote. */
	val onStop: () -> Unit = {},
	/** Leaves the player. */
	val onLeave: () -> Unit = {},
	val onSkip: (PlayerSegment) -> Unit = {},
	/** Plays [UpNext] now. */
	val onPlayNext: () -> Unit = {},
	/** The offer was turned down: the next episode must not start by itself any more. */
	val onDismissUpNext: () -> Unit = {},
	/** A list of choices was opened, or its notice asked to load it again. */
	val onOpenChoices: (PlayerSetting) -> Unit = {},
	val onCloseChoices: (PlayerSetting) -> Unit = {},
	val onChoose: (setting: PlayerSetting, option: String) -> Unit = { _, _ -> },
	/** Changes a stepped value by -1 or 1. */
	val onStep: (setting: PlayerSetting, step: Int) -> Unit = { _, _ -> },
	val onReset: (PlayerSetting) -> Unit = {},
	val onToggle: (setting: PlayerSetting, checked: Boolean) -> Unit = { _, _ -> },
	val onRetry: () -> Unit = {},
	/** Plays the same title from the start, offered at the end of playback. */
	val onRestart: () -> Unit = {},
	/** Somebody is still watching. */
	val onContinue: () -> Unit = {},
)
