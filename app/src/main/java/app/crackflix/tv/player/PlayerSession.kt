package app.crackflix.tv.player

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.player.PlayerActions
import app.crackflix.tv.ui.player.PlayerSetting
import app.crackflix.tv.ui.player.PlayerState
import app.crackflix.tv.ui.player.PlayerStats
import app.crackflix.tv.ui.player.PlayerStatus
import app.crackflix.tv.ui.player.PlayerTimeline
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import java.util.UUID
import kotlin.math.ceil
import kotlin.time.Duration.Companion.seconds

/**
 * One stay in the player: turns what [playback] does into what the overlay shows, and what the user wants into calls. The page that
 * owns the player reports what happens through the `on…` functions. Everything runs on the main thread.
 *
 * @param hidesControls whether the controls go away after a while without input.
 */
class PlayerSession(
	private val playback: Playback,
	private val host: PlayerHost,
	private val mapper: PlayerMapper,
	private val preferences: PlayerPreferences,
	segments: MediaSegmentRepository,
	subtitles: SubtitleSearch,
	private val thumbnails: ThumbnailSource,
	private val scope: CoroutineScope,
	private val hidesControls: Boolean = true,
) {
	private val _state = MutableStateFlow(PlayerState(title = "", status = PlayerStatus.Loading))
	val state: StateFlow<PlayerState> = _state.asStateFlow()

	private var position by mutableLongStateOf(0)
	private var duration by mutableStateOf<Long?>(null)
	private var buffered by mutableLongStateOf(0)

	/** Seconds until the next item starts by itself. */
	private var nextIn by mutableStateOf<Int?>(null)

	/** What changes all the time, for the scrubber. There is another one for every file. */
	var timeline: PlayerTimeline by mutableStateOf(timelineWith(null))
		private set

	private val moves = Moves(playback)
	private val offers = PlayerOffers(playback, preferences, segments, scope, onLoaded = ::publish)
	private val downloads = SubtitleDownloads(playback, subtitles, mapper, scope, onChange = ::describe)

	/** What is known about the item and its stream. The state adds what changes while it plays. */
	private var details = _state.value
	private var item: UUID? = null
	private var file: String? = null

	/** Whether the item was played to its end. The queue is at the next one by then. */
	var isFinished = false
		private set
	private var isAsking = false

	/** The next item was turned down, so it does not start by itself. */
	private var isDeclined = false

	/** The next item was asked for before this one was over. */
	private var isAccepted = false
	private var countdown: Job? = null

	private var failure: Notice? = null
	private var isSlow = false
	private var patience: Job? = null

	private var stats: PlayerStats? = null
	private var statsJob: Job? = null

	val actions = PlayerActions(
		onPlay = playback::play,
		onPause = playback::pause,
		onSeek = ::seek,
		onPrevious = playback::playPrevious,
		onNext = { if (isFinished) openNext() else playback.playNext() },
		onStop = host::leave,
		onLeave = host::leave,
		onSkip = { segment -> offers.endOf(segment)?.let(moves::skip) },
		onPlayNext = ::playNext,
		onDismissUpNext = ::declineNext,
		onOpenChoices = { setting ->
			if (setting == PlayerSetting.SubtitleDownload) downloads.open()
			describe()
		},
		onCloseChoices = { setting -> if (setting == PlayerSetting.SubtitleDownload) downloads.close() },
		onChoose = ::choose,
		onToggle = { setting, checked -> if (setting == PlayerSetting.Stats) showStats(checked) },
		onRetry = { host.open(playback.position) },
		onRestart = host::openPrevious,
		onContinue = {
			host.confirmWatching()
			openNext()
		},
	)

	/** Another item, or a new stream of the same one. */
	fun onStreamChanged() {
		follow()
		describe()
	}

	/** Called about twice a second while the picture moves. */
	fun onProgress() {
		// First, because a move that waits in one item is not for the next.
		follow()
		if (playback.isPlaying) moves.arrived()
		publish()
	}

	/** Playback started, stopped, paused or stalled. */
	fun onPlaybackChanged() {
		follow()
		publish()
	}

	/** Other tracks play, or at another speed. */
	fun onTracksChanged() = describe()

	/** The item is over and the queue is at the next one, which starts only when [host] opens it. */
	fun onFinished(askToContinue: Boolean) {
		if (isFinished) return
		val startsByItself = !isDeclined && preferences.nextTimeout > 0
		val wasOffered = _state.value.upNext != null
		isFinished = true
		if (isAccepted || !askToContinue && startsByItself && wasOffered) return host.open()

		isAsking = askToContinue
		publish()
		countdown = scope.launch {
			if (askToContinue) {
				delay(preferences.watchingTimeout)
				host.leave()
			} else if (startsByItself) {
				for (second in ceil(preferences.nextTimeout / 1e3).toInt() downTo 1) {
					nextIn = second
					delay(1.seconds)
				}
				host.open()
			}
		}
	}

	/** Playback stopped because of a problem, after the player has tried what it could. */
	fun onFailed() {
		failure = mapper.failure()
		publish()
	}

	/** Starts over when the queue has moved on. */
	private fun follow() {
		val current = playback.item ?: return
		if (isFinished || current.id == item) return
		item = current.id
		isDeclined = false
		// Neither problem says anything about the next item.
		failure = null
		watch(isLoading = false)
		moves.reset()
		downloads.clear()
		offers.load(current)
		describe()
	}

	private fun describe() {
		val item = playback.item ?: return
		if (isFinished) return
		details = mapper.opening(item).copy(
			chips = mapper.chips(playback),
			settings = mapper.settings(playback, downloads.choices, showsStats = statsJob != null),
			controlsTimeout = ControlsTimeout.takeIf { hidesControls },
		)
		val source = playback.source
		if (source != null && source.id != file) {
			file = source.id
			timeline = timelineWith(thumbnails.thumbnails(item, source, scope))
		}
		publish()
	}

	private fun timelineWith(thumbnails: Thumbnails?) = PlayerTimeline(
		position = { position },
		duration = { duration },
		buffered = { buffered },
		upNextIn = { nextIn },
		thumbnail = thumbnails?.let { it::at },
	)

	private fun publish() {
		position = playback.position
		duration = playback.duration.takeIf { it > 0 }
		buffered = playback.buffered

		val status = when {
			isFinished -> PlayerStatus.Ended
			!playback.hasStarted -> PlayerStatus.Loading
			playback.isStalled && !playback.isPaused -> PlayerStatus.Buffering
			else -> PlayerStatus.Ready
		}
		watch(isLoading = status == PlayerStatus.Loading)
		val isNextDue = status != PlayerStatus.Loading && !isFinished && offers.isNextDue()
		if (!isFinished) nextIn = if (isNextDue && !isDeclined && preferences.nextTimeout > 0) offers.secondsLeft() else null
		_state.value = details.copy(
			status = status,
			isPaused = playback.isPaused,
			canSeek = playback.canSeek,
			hasPrevious = playback.hasPrevious && !isFinished,
			hasNext = playback.next != null || isFinished,
			segment = offers.segment(),
			upNext = when {
				isFinished -> playback.item
				isNextDue -> playback.next
				else -> null
			}?.let(mapper::upNext),
			stats = stats,
			failure = failure ?: if (isSlow) mapper.slow() else null,
			isAskingToContinue = isAsking,
		)
	}

	/** Says so when the first picture takes too long, since not every problem is reported. The message goes away if it still arrives. */
	private fun watch(isLoading: Boolean) {
		if (!isLoading) {
			patience?.cancel()
			patience = null
			isSlow = false
		} else if (patience == null) {
			patience = scope.launch {
				delay(Patience)
				isSlow = true
				publish()
			}
		}
	}

	private fun seek(target: Long) {
		moves.seek(target)
		publish()
	}

	/** Finishes the item for the server too, so it is not among those to go on with. */
	private fun playNext() {
		if (isFinished) return openNext()
		isAccepted = true
		moves.skip(playback.duration)
	}

	/** The item is over and somebody wants to go on, so the countdown has no say any more. */
	private fun openNext() {
		countdown?.cancel()
		host.open()
	}

	private fun declineNext() {
		isDeclined = true
		countdown?.cancel()
		nextIn = null
	}

	private fun choose(setting: PlayerSetting, option: String) {
		when (setting) {
			PlayerSetting.Subtitles -> playback.selectSubtitleTrack(option.takeIf { it != PlayerMapper.NoTrack }?.toInt())
			PlayerSetting.Audio -> playback.selectAudioTrack(option.toInt())
			PlayerSetting.Quality -> if (option != preferences.maxBitrate) {
				preferences.maxBitrate = option
				playback.reload()
			}
			PlayerSetting.Speed -> playback.speed = option.toFloat()
			PlayerSetting.Zoom -> playback.zoom = ZoomMode.valueOf(option)
			PlayerSetting.Chapters -> seek(option.toLong())
			PlayerSetting.SubtitleDownload -> downloads.add(option)
			PlayerSetting.SubtitleDelay, PlayerSetting.AudioDelay, PlayerSetting.Stats -> Unit
		}
		describe()
	}

	private fun showStats(show: Boolean) {
		statsJob?.cancel()
		stats = null
		statsJob = if (!show) null else scope.launch {
			while (isActive) {
				stats = mapper.stats(playback)
				publish()
				delay(StatsInterval)
			}
		}
		describe()
	}

	private companion object {
		const val ControlsTimeout = 5_000L
		val Patience = 45.seconds
		val StatsInterval = 1.seconds
	}
}
