package app.crackflix.tv.settings

import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.SettingsSectionId
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.preference.constant.RefreshRateSwitchingBehavior
import org.jellyfin.androidtv.preference.constant.StillWatchingBehavior
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentRepository
import org.jellyfin.sdk.model.api.MediaSegmentType
import java.text.DecimalFormat

/** What happens before, during and after playing something. */
internal class PlaybackSettings(
	private val preferences: UserPreferences,
	private val server: ServerSettings,
	private val segments: MediaSegmentRepository,
	private val television: Television,
) : SettingsPart {
	override val id = SettingsSectionId.Playback

	override fun SettingsContent.describe() {
		notice = serverNotice(server)
		group(R.string.crackflix_settings_next_episode) { nextEpisode() }
		group(R.string.crackflix_settings_skipping) { skipping() }
		group(R.string.crackflix_settings_segments) {
			for ((type, title) in SegmentTitles) {
				val action = StoredValue(
					default = if (type in SkippedByDefault) MediaSegmentAction.ASK_TO_SKIP else MediaSegmentAction.NOTHING,
					read = { segments.getDefaultSegmentTypeAction(type) },
					write = { segments.setDefaultSegmentTypeAction(type, it) },
				)
				choice("segment-${type.serialName.lowercase()}", action, title, MediaSegmentAction.entries)
			}
		}
		group(R.string.crackflix_settings_picture) { picture() }
	}

	private fun SettingsContent.Rows.nextEpisode() {
		toggle(
			"queue",
			preferences.stored(UserPreferences.mediaQueuingEnabled),
			R.string.lbl_tv_queuing,
			R.string.crackflix_settings_queue_detail,
		)
		choice(
			"next-up",
			preferences.storedChoice(UserPreferences.nextUpBehavior),
			R.string.crackflix_settings_next_up,
			NextUpBehavior.entries,
			R.string.crackflix_settings_next_up_detail,
		)
		slider(
			id = "next-up-countdown",
			value = preferences.stored(UserPreferences.nextUpTimeout),
			title = strings[R.string.crackflix_settings_countdown],
			steps = (0..MaxCountdown).map { it * Second },
			detail = strings[R.string.crackflix_settings_countdown_detail],
		) { if (it == 0) strings[R.string.crackflix_settings_off] else seconds(it) }
		choice(
			"still-watching",
			preferences.storedChoice(UserPreferences.stillWatchingBehavior),
			R.string.crackflix_settings_still_watching,
			listOf(
				StillWatchingBehavior.DISABLED,
				StillWatchingBehavior.SHORT,
				StillWatchingBehavior.DEFAULT,
				StillWatchingBehavior.LONG,
				StillWatchingBehavior.VERY_LONG,
			),
			R.string.crackflix_settings_still_watching_detail,
		)
	}

	private fun SettingsContent.Rows.skipping() {
		slider(
			id = "skip-back",
			value = server.value(UserSettingPreferences.skipBackLength),
			title = strings[R.string.crackflix_settings_skip_back],
			steps = SkipLengths,
			isKnown = server.isLoaded,
		) { seconds(it) }
		slider(
			id = "skip-forward",
			value = server.value(UserSettingPreferences.skipForwardLength),
			title = strings[R.string.crackflix_settings_skip_forward],
			steps = SkipLengths,
			isKnown = server.isLoaded,
		) { seconds(it) }
		choice(
			id = "resume-rewind",
			value = preferences.stored(UserPreferences.resumeSubtractDuration).map({ it.toIntOrNull() ?: 0 }, Int::toString),
			title = strings[R.string.crackflix_settings_resume_rewind],
			options = ResumeRewinds,
			detail = strings[R.string.crackflix_settings_resume_rewind_detail],
		) { seconds ->
			when {
				seconds == 0 -> strings[R.string.crackflix_settings_off]
				seconds < SecondsPerMinute -> strings.quantity(R.plurals.seconds, seconds)
				else -> strings.quantity(R.plurals.minutes, seconds / SecondsPerMinute)
			}
		}
	}

	private fun SettingsContent.Rows.picture() {
		toggle(
			"prerolls",
			preferences.stored(UserPreferences.cinemaModeEnabled),
			R.string.crackflix_settings_prerolls,
			R.string.crackflix_settings_prerolls_detail,
		)
		choice("zoom", preferences.storedChoice(UserPreferences.playerZoomMode), R.string.crackflix_settings_zoom, ZoomMode.entries)
		choice(
			"refresh-rate",
			preferences.storedChoice(UserPreferences.refreshRateSwitchingBehavior),
			R.string.crackflix_settings_refresh_rate,
			RefreshRateSwitchingBehavior.entries,
			R.string.crackflix_settings_refresh_rate_detail,
		)
		slider(
			id = "start-delay",
			value = preferences.stored(UserPreferences.videoStartDelay),
			title = strings[R.string.crackflix_settings_start_delay],
			steps = (0L..MaxStartDelay step StartDelayStep).toList(),
			detail = strings[R.string.crackflix_settings_start_delay_detail],
		) {
			if (it == 0L) strings[R.string.crackflix_settings_off]
			else strings[R.string.crackflix_settings_seconds, Decimals.format(it / Second.toFloat())]
		}

		if (television.players.isNotEmpty()) choice(
			id = "player",
			value = StoredValue(ThisApp, { television.player?.id ?: ThisApp }) { id -> television.player = television.players.find { it.id == id } },
			title = strings[R.string.crackflix_settings_player],
			options = listOf(ThisApp) + television.players.map { it.id },
			detail = strings[R.string.crackflix_settings_player_detail],
			icon = CrackflixIcons.ExternalLink.takeIf { television.player != null },
		) { id -> television.players.find { it.id == id }?.name ?: strings[R.string.app_name] }
	}

	private fun SettingsContent.Rows.seconds(millis: Int) = strings[R.string.crackflix_settings_seconds, (millis / Second).toString()]

	private companion object {
		const val Second = 1000
		const val SecondsPerMinute = 60
		const val MaxCountdown = 30
		const val MaxStartDelay = 5000L
		const val StartDelayStep = 250L
		const val ThisApp = "this-app"

		val Decimals get() = DecimalFormat("0.##")
		val SkipLengths = (5..30 step 5).map { it * Second }
		val ResumeRewinds = listOf(0, 3, 5, 7, 10, 20, 30, 60, 120, 300)

		val SkippedByDefault = setOf(MediaSegmentType.INTRO, MediaSegmentType.OUTRO)
		val SegmentTitles = listOf(
			MediaSegmentType.INTRO to R.string.segment_type_intro,
			MediaSegmentType.OUTRO to R.string.crackflix_settings_segment_credits,
			MediaSegmentType.RECAP to R.string.segment_type_recap,
			MediaSegmentType.PREVIEW to R.string.segment_type_preview,
			MediaSegmentType.COMMERCIAL to R.string.segment_type_commercial,
		)
	}
}
