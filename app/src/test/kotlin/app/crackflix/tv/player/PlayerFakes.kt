package app.crackflix.tv.player

import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.id
import app.crackflix.tv.item.ItemText
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.RemoteSubtitleInfo
import org.jellyfin.sdk.model.extensions.inWholeTicks
import java.util.UUID
import kotlin.time.Duration

/** Does nothing by itself: a test sets what the player does, and reads what it was told in [calls]. */
class FakePlayback(override var item: BaseItemDto?) : Playback {
	val calls = mutableListOf<String>()

	override var next: BaseItemDto? = null
	override var hasPrevious = false
	override var source: MediaSourceInfo? = item?.mediaSources?.firstOrNull()
	override var method: PlayMethod? = PlayMethod.DIRECT_PLAY
	override var hasStarted = true
	override var isStalled = false
	override val isPlaying get() = hasStarted && !isStalled && !isPaused
	override var isPaused = false
	override var canSeek = true
	override var position = 0L
	override var duration = 0L
	override var buffered = 0L
	override var audioTrack: Int? = null
	override var subtitleTrack: Int? = null
	override var speed = 1f
	override var zoom = ZoomMode.FIT
	var statistics = PlaybackStatistics()

	override fun play() = call("play").also { isPaused = false }
	override fun pause() = call("pause").also { isPaused = true }
	override fun seek(position: Long) = call("seek $position")
	override fun skipTo(position: Long) = call("skip to $position")
	override fun playNext() = call("next")
	override fun playPrevious() = call("previous")
	override fun selectAudioTrack(index: Int) = call("audio $index").also { audioTrack = index }
	override fun selectSubtitleTrack(index: Int?) = call("subtitles $index").also { subtitleTrack = index }
	override fun reload(subtitles: MediaStream?) = call("reload ${subtitles?.index}")
	override fun statistics() = statistics

	private fun call(name: String) {
		calls += name
	}
}

class FakeHost : PlayerHost {
	val calls = mutableListOf<String>()

	override fun leave() = call("leave")
	override fun open(position: Long) = call("open $position")
	override fun openPrevious() = call("open previous")
	override fun confirmWatching() = call("confirm")

	private fun call(name: String) {
		calls += name
	}
}

class FakePlayerPreferences : PlayerPreferences {
	override var skipBack = 10_000L
	override var skipForward = 30_000L
	override var offersNext = true
	override var showsNextDetails = true
	override var nextTimeout = 7_000L
	override var watchingTimeout = 10_000L
	override var maxBitrate = "100"
	override var fallbackBitrates = listOf("100")
	override val bitrates = listOf("200", "100", "20", "10", "5", "0.72")
}

/** Every kind of part does what [actions] says, which is nothing if it is not in there. */
class FakeSegments(var segments: suspend (UUID) -> List<MediaSegmentDto> = { emptyList() }) : MediaSegmentRepository {
	val actions = mutableMapOf(
		MediaSegmentType.INTRO to MediaSegmentAction.ASK_TO_SKIP,
		MediaSegmentType.OUTRO to MediaSegmentAction.ASK_TO_SKIP,
	)

	override fun getDefaultSegmentTypeAction(type: MediaSegmentType) = actions[type] ?: MediaSegmentAction.NOTHING
	override fun setDefaultSegmentTypeAction(type: MediaSegmentType, action: MediaSegmentAction) = actions.set(type, action)
	override suspend fun getSegmentsForItem(item: BaseItemDto) = segments(item.id)
	override fun getMediaSegmentAction(segment: MediaSegmentDto) = getDefaultSegmentTypeAction(segment.type)
}

fun segment(type: MediaSegmentType, start: Duration, end: Duration) =
	MediaSegmentDto(id(8000 + type.ordinal), id(0), type, start.inWholeTicks, end.inWholeTicks)

class FakeSubtitleSearch : SubtitleSearch {
	override var isAllowed = true
	var onSearch: suspend () -> List<RemoteSubtitleInfo> = { emptyList() }
	var onAdd: suspend (String) -> MediaStream? = { null }

	override suspend fun search(item: UUID) = onSearch()
	override suspend fun add(item: UUID, source: MediaSourceInfo, subtitles: String) = onAdd(subtitles)
}

fun playerMapper(preferences: PlayerPreferences = FakePlayerPreferences()): PlayerMapper {
	val clock = TestClock()
	val text = MediaText(TestStrings, clock)
	return PlayerMapper(TestStrings, text, ItemText(TestStrings, text, clock), ItemArt(testApi()), preferences)
}
