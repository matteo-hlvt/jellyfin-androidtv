package app.crackflix.tv.player

import android.os.Bundle
import android.view.KeyEvent
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.accessibility.AccessibilityManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.content.getSystemService
import androidx.core.view.isVisible
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.ui.player.PlayerController
import app.crackflix.tv.ui.player.PlayerStatus
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.flow.first
import org.jellyfin.androidtv.ui.InteractionTrackerViewModel
import org.jellyfin.androidtv.ui.navigation.Destinations
import org.jellyfin.androidtv.ui.navigation.NavigationRepository
import org.jellyfin.androidtv.ui.playback.ControllerPlayback
import org.jellyfin.androidtv.ui.playback.CustomPlaybackOverlayFragment
import org.jellyfin.androidtv.ui.playback.PlaybackControllerContainer
import org.jellyfin.androidtv.ui.playback.VideoQueueManager
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.LocationType
import org.koin.android.ext.android.get
import org.koin.android.ext.android.inject
import java.util.UUID
import androidx.compose.ui.input.key.KeyEvent as ComposeKeyEvent

/**
 * Plays the queue with the player of the original client, and puts the overlay of Crackflix in the place of the original controls.
 * Live television keeps those, because they come with the guide and the list of channels.
 */
class PlayerFragment : CustomPlaybackOverlayFragment(), PlayerHost {
	private val controllers by inject<PlaybackControllerContainer>()
	private val queue by inject<VideoQueueManager>()
	private val navigation by inject<NavigationRepository>()
	private val interactions by inject<InteractionTrackerViewModel>()
	private val intro by inject<Intro>()

	private val isLive by lazy { queue.getCurrentVideoQueue().getOrNull(queue.getCurrentMediaPosition())?.type == BaseItemKind.TV_CHANNEL }

	/** Whether the player still belongs to this page. The controller lets go of it when it has ended playback. */
	private val isOwner get() = controllers.playbackController?.fragment === this
	private var isLeaving = false

	private var overlay: ComposeView? = null
	private var keys: PlayerController? = null
	private var playback: ControllerPlayback? = null
	private var session: PlayerSession? = null

	override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View? {
		val view = super.onCreateView(inflater, container, savedInstanceState)
		if (isLive) return view

		// The controller depends on the original controls, so they stay, but nobody sees them and the remote cannot get there.
		binding.leanbackFragment.isVisible = false
		binding.leanbackFragment.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
		binding.skipOverlay.isVisible = false
		overlay = ComposeView(inflater.context).apply {
			setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
			binding.root.addView(this, MATCH_PARENT, MATCH_PARENT)
		}
		return view
	}

	override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
		// Before the player is made, which has to share the television with the intro.
		if (startsWithIntro()) intro.playBefore(this, ::awaitPicture, ::awaitContent)
		super.onViewCreated(view, savedInstanceState)
		val controller = controllers.playbackController
		if (isLive || !isOwner || controller == null) return

		val playback = ControllerPlayback(controller, queue, display = view::getDisplay)
		val session = PlayerSession(
			playback = playback,
			host = this,
			mapper = get(),
			preferences = get(),
			segments = get(),
			subtitles = get(),
			thumbnails = get(),
			scope = viewLifecycleOwner.lifecycleScope,
			// Somebody who listens to the controls needs more time than there is.
			hidesControls = requireContext().getSystemService<AccessibilityManager>()?.isTouchExplorationEnabled != true,
		)
		playback.observe(session, ::onReleased)
		overlay?.setContent { PlayerPage(session, onController = { keys = it }) }
		this.playback = playback
		this.session = session
	}

	/** Movies and episodes that start from the beginning do, but only when somebody opens them, and once if this page is made anew. */
	private fun startsWithIntro(): Boolean {
		val arguments = requireArguments()
		val isOpened = arguments.getBoolean(ArgumentIntro)
		arguments.putBoolean(ArgumentIntro, false)
		if (!isOpened || arguments.getInt("Position") > 0) return false
		// Trailers can come first: those the server puts in front of a movie.
		val title = queue.getCurrentVideoQueue().drop(queue.getCurrentMediaPosition()).firstOrNull { it.type != BaseItemKind.TRAILER }
		// For an episode that does not exist there is only a question.
		return (title?.type == BaseItemKind.MOVIE || title?.type == BaseItemKind.EPISODE) && title.locationType != LocationType.VIRTUAL
	}

	/** The player is ready once it has put the first picture on the screen, even if it must not run yet. */
	private suspend fun awaitPicture() {
		while (playback?.isStalled == true && session?.state?.value?.failure == null) awaitFrame()
	}

	private suspend fun awaitContent() {
		session?.state?.first { it.status != PlayerStatus.Loading || it.failure != null }
	}

	override fun onDestroyView() {
		super.onDestroyView()
		overlay = null
		keys = null
		playback = null
		session = null
	}

	// What the controller tells the original controls.

	override fun setCurrentTime(time: Long) {
		if (isLive) return super.setCurrentTime(time)
		playback?.onProgress()
		session?.onProgress()
	}

	override fun setPlayPauseActionState(state: Int) {
		if (isLive) super.setPlayPauseActionState(state) else session?.onPlaybackChanged()
	}

	override fun setFadingEnabled(value: Boolean) {
		if (isLive) super.setFadingEnabled(value) else session?.onPlaybackChanged()
	}

	override fun updateDisplay() {
		if (isLive) super.updateDisplay() else session?.onStreamChanged()
	}

	override fun showNextUp(id: UUID) {
		if (isLive) super.showNextUp(id) else session?.onFinished(askToContinue = false)
	}

	override fun showStillWatching(id: UUID) {
		if (isLive) super.showStillWatching(id) else session?.onFinished(askToContinue = true)
	}

	override fun show() {
		if (isLive) super.show()
	}

	override fun hide() {
		if (isLive) super.hide()
	}

	/** The overlay has already seen these keys if it has focus. */
	override fun onKey(view: View?, keyCode: Int, event: KeyEvent): Boolean =
		if (isLive) super.onKey(view, keyCode, event) else overlay?.hasFocus() == false && keys?.onKeyEvent(ComposeKeyEvent(event)) == true

	/**
	 * The controller calls this at the end of the queue, but also after an error, about which it only shows a short message. It lets go
	 * of this page right after the former.
	 */
	override fun closePlayer() {
		val view = view
		if (isLive || !isResumed || !isOwner || view == null) return leave()
		view.post {
			// The question whether to go on after an episode that does not exist has been answered.
			val isMissing = playback?.item?.locationType == LocationType.VIRTUAL
			if (isOwner && !isMissing) session?.onFailed() else leave()
			// What went wrong is more important.
			intro.skip()
		}
	}

	/** With some settings the controller only ends playback when there is something left in the queue, and leaves this page as it is. */
	private fun onReleased() {
		if (isResumed && session?.isFinished == false) open()
	}

	override fun leave() {
		// This would close the page that takes over.
		if (isLeaving) return
		isLeaving = true
		super.closePlayer()
	}

	override fun open(position: Long) {
		if (isLeaving) return
		isLeaving = true
		// The next page brings a controller of its own, and nobody would release the player of this one.
		if (isOwner) controllers.playbackController?.endPlayback()
		navigation.navigate(Destinations.videoPlayer(position.toInt(), hasIntro = false), true)
	}

	override fun openPrevious() {
		queue.setCurrentMediaPosition(queue.getCurrentMediaPosition() - 1)
		open()
	}

	override fun staysOpen() = session?.isFinished == true

	override fun confirmWatching() = interactions.notifyStillWatching()

	companion object {
		/** Whether this page plays the intro before a title that starts from the beginning. */
		const val ArgumentIntro = "Intro"
	}
}
