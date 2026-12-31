package app.crackflix.tv.app

import app.crackflix.tv.id
import app.crackflix.tv.playback.PlaybackStarter
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.ui.playback.PlaybackController
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.extensions.inWholeTicks
import org.jellyfin.sdk.model.extensions.ticks
import org.robolectric.annotation.Config
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/**
 * The player of the original client behind the controls of this app. It really plays, although only sound without a picture, and by
 * the clock of the test: that is why it cannot use the one of the computer, which it would do in the package named below.
 */
@Config(shadows = [PatientAudioTrack::class], instrumentedPackages = ["androidx.media3.common.util"])
abstract class PlayerTest : AppTest() {
	protected val preferences get() = koin<UserPreferences>()
	protected val controller: PlaybackController? get() = koin<PlaybackControllerContainer>().playbackController

	/** Zero when nothing plays. */
	protected val position: Duration get() = controller?.currentPosition?.milliseconds ?: Duration.ZERO
	protected val BaseItemDto.length: Duration get() = runTimeTicks!!.ticks

	/** All of one series, in their order. */
	protected val episodes = jellyfin.library.episodes.filter { it.seriesId == jellyfin.library.series.first().id }

	protected fun part(episode: BaseItemDto, type: MediaSegmentType, start: Duration, end: Duration) =
		MediaSegmentDto(id(8000 + type.ordinal), episode.id, type, start.inWholeTicks, end.inWholeTicks)

	/** Starts [item] from Home. */
	protected fun play(item: BaseItemDto, from: Duration? = null) {
		openApp()
		waitForText("Recently added Movies")
		onActivity { activity -> MainScope().launch { koin<PlaybackStarter>().play(activity, item.id, from) } }
	}

	/** Waits until [item] plays and nothing covers it. */
	protected fun waitForPicture(item: BaseItemDto) = waitForText("Playing ${item.seriesName ?: item.name}").also {
		waitFor("${item.name} to play") { controller?.run { isPlaying && currentlyPlayingItem?.id == item.id } == true }
	}

	/** Moves without the remote, like the server does for another device. */
	protected fun seek(position: Duration) = onActivity { controller!!.seek(position.inWholeMilliseconds) }

	/** Lets [time] go by. The player has a thread of its own, which has to keep up. */
	protected fun watch(time: Duration) = repeat((time / Step).toInt()) {
		Thread.sleep(StepPause)
		settle(Step.inWholeMilliseconds)
	}

	protected fun waitForPosition(position: Duration) = waitFor("$position") { this.position >= position }

	private companion object {
		val Step = 500.milliseconds
		const val StepPause = 10L
	}
}
