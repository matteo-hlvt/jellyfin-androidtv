package app.crackflix.tv.player

import app.crackflix.tv.ui.player.PlayerSegment
import app.crackflix.tv.ui.player.SegmentKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.androidtv.util.sdk.end
import org.jellyfin.androidtv.util.sdk.start
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import kotlin.math.ceil
import kotlin.time.Duration.Companion.milliseconds

/** What the user can skip, or go on with, at the current position of an item. */
internal class PlayerOffers(
	private val playback: Playback,
	private val preferences: PlayerPreferences,
	private val segments: MediaSegmentRepository,
	private val scope: CoroutineScope,
	private val onLoaded: () -> Unit,
) {
	/** The parts the user wants to be asked about. The player skips others by itself. */
	private var parts = emptyList<MediaSegmentDto>()
	private var loading: Job? = null

	fun load(item: BaseItemDto) {
		parts = emptyList()
		loading?.cancel()
		loading = scope.launch {
			val all = segments.getSegmentsForItem(item)
			// It answers with nothing when it is cancelled, instead of stopping here.
			ensureActive()
			parts = all.filter { it.kind != null && segments.getMediaSegmentAction(it) == MediaSegmentAction.ASK_TO_SKIP }
			onLoaded()
		}
	}

	/** The part that plays. */
	fun segment(): PlayerSegment? {
		val now = playback.position.milliseconds
		val part = parts.find { now >= it.start && now < it.end - MediaSegmentRepository.SkipMinDuration } ?: return null
		return PlayerSegment(part.id.toString(), part.kind ?: return null)
	}

	/** Where the part [segment] ends, in milliseconds. */
	fun endOf(segment: PlayerSegment): Long? = parts.find { it.id.toString() == segment.id }?.end?.inWholeMilliseconds

	/**
	 * Whether it is time to offer the next episode. That is from the closing credits on, if the server knows where they are and the user
	 * wants to be asked about them. Otherwise it is for as long before the end as the settings say.
	 */
	fun isNextDue(): Boolean {
		val length = playback.duration
		if (!preferences.offersNext || playback.item?.type != BaseItemKind.EPISODE || length < MinLength) return false
		val credits = parts.find { it.type == MediaSegmentType.OUTRO && it.end.inWholeMilliseconds >= length - EndMargin }
		val start = minOf(credits?.start?.inWholeMilliseconds ?: length, length - preferences.nextTimeout)
		return start < length && playback.position >= start
	}

	/** Seconds until the item is over, at the speed it plays. */
	fun secondsLeft(): Int {
		val speed = playback.speed.takeIf { it > 0 } ?: 1f
		return ceil((playback.duration - playback.position) / speed / 1e3).toInt().coerceAtLeast(0)
	}

	private companion object {
		/** Shorter items are over before an offer makes sense. */
		const val MinLength = 60_000L

		/** Credits that stop this close to the end of the item last until its end. */
		const val EndMargin = 15_000L
	}
}

private val MediaSegmentDto.kind: SegmentKind?
	get() = when (type) {
		MediaSegmentType.INTRO -> SegmentKind.Intro
		MediaSegmentType.OUTRO -> SegmentKind.Credits
		MediaSegmentType.RECAP -> SegmentKind.Recap
		MediaSegmentType.PREVIEW -> SegmentKind.Preview
		MediaSegmentType.COMMERCIAL -> SegmentKind.Commercial
		MediaSegmentType.UNKNOWN -> null
	}
