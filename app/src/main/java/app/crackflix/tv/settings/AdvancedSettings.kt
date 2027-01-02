package app.crackflix.tv.settings

import android.os.Build
import app.crackflix.tv.item.ItemText
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsSectionId
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.TelemetryPreferences
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.constant.AVCLevel
import org.jellyfin.androidtv.preference.constant.AudioBehavior
import org.jellyfin.androidtv.preference.constant.BitstreamAudioFormat
import org.jellyfin.androidtv.preference.constant.BitstreamAudioMode
import org.jellyfin.androidtv.preference.constant.BufferLength
import org.jellyfin.androidtv.preference.constant.HEVCLevel
import org.jellyfin.androidtv.preference.constant.HdrFormat
import org.jellyfin.androidtv.preference.constant.HdrOverrideMode

/** What the player may use, how much it keeps, and facts about this television for when something does not work. */
internal class AdvancedSettings(
	private val preferences: UserPreferences,
	private val telemetry: TelemetryPreferences,
	private val television: Television,
	private val itemText: ItemText,
) : SettingsPart {
	private var cache: Television.Cache? = null

	override val id = SettingsSectionId.Advanced

	override fun SettingsContent.describe() {
		group(R.string.crackflix_settings_engine) { engine() }
		group(R.string.crackflix_settings_network) { network() }
		group(R.string.crackflix_settings_audio) { audio() }
		group(R.string.crackflix_settings_hdr) {
			for (format in HdrFormat.entries) choice(
				"hdr-${format.name.lowercase()}",
				preferences.storedChoice(format.preference),
				format.nameRes,
				HdrOverrideMode.entries,
				format.descriptionRes,
			)
		}
		endGroup(R.string.crackflix_settings_device) {
			add(FactsBlock("device", television.facts()))
		}
		endGroup(R.string.crackflix_settings_diagnostics) {
			toggle("debug-logging", preferences.stored(UserPreferences.debuggingEnabled), R.string.crackflix_settings_debug)
			toggle("crash-reports", telemetry.stored(TelemetryPreferences.crashReportEnabled), R.string.crackflix_settings_crashes)
			toggle(
				"crash-logs",
				telemetry.stored(TelemetryPreferences.crashReportIncludeLogs),
				R.string.crackflix_settings_crash_logs,
				enabled = telemetry[TelemetryPreferences.crashReportEnabled],
			)
			action(SettingsAction.Original, R.string.crackflix_settings_more, strings[R.string.crackflix_settings_more_detail])
			action(
				"erase",
				R.string.crackflix_settings_erase,
				icon = CrackflixIcons.RotateCcw,
				isDestructive = true,
				confirmation = strings.confirmation(
					R.string.crackflix_settings_erase_title,
					R.string.crackflix_settings_erase_message,
					R.string.crackflix_settings_erase,
				),
			) { television.eraseApp() }
		}
	}

	private fun SettingsContent.Rows.engine() {
		choice(
			id = "bitrate",
			value = preferences.stored(UserPreferences.maxBitrate),
			title = strings[R.string.pref_max_bitrate_title],
			// The original client lists them from high to low.
			options = television.bitrates.reversed(),
			detail = strings[R.string.crackflix_settings_bitrate_detail],
			icon = CrackflixIcons.Gauge,
		) { itemText.bitrateLimit(it) }
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) toggle(
			"software-codecs",
			preferences.stored(UserPreferences.softwareCodecsEnabled),
			R.string.crackflix_settings_software,
			R.string.crackflix_settings_software_detail,
			CrackflixIcons.Cpu,
		)
		choice(
			"avc-level",
			preferences.storedChoice(UserPreferences.userAVCLevel),
			R.string.crackflix_settings_avc,
			AVCLevel.entries,
			R.string.crackflix_settings_level_detail,
			CrackflixIcons.Film,
			canStep = false,
		)
		choice(
			"hevc-level",
			preferences.storedChoice(UserPreferences.userHEVCLevel),
			R.string.crackflix_settings_hevc,
			HEVCLevel.entries,
			R.string.crackflix_settings_level_detail,
			CrackflixIcons.Film,
			canStep = false,
		)
		toggle(
			"live-direct",
			preferences.stored(UserPreferences.liveTvDirectPlayEnabled),
			R.string.crackflix_settings_live_direct,
			R.string.crackflix_settings_live_direct_detail,
			CrackflixIcons.Radio,
		)
	}

	private fun SettingsContent.Rows.network() {
		choice(
			"buffer",
			preferences.storedChoice(UserPreferences.bufferLength),
			R.string.crackflix_settings_buffer,
			BufferLength.entries,
			R.string.crackflix_settings_buffer_detail,
			CrackflixIcons.Waves,
		)
		cache?.let { cache ->
			usage(
				id = "artwork-cache",
				title = R.string.crackflix_settings_cache,
				fraction = if (cache.limit > 0) cache.used.toFloat() / cache.limit else 0f,
				used = strings[R.string.crackflix_settings_of, television.size(cache.used), television.size(cache.limit)],
				button = R.string.crackflix_settings_cache_clear,
				icon = CrackflixIcons.Image,
				enabled = cache.used > 0,
			) {
				television.clearArtworkCache()
				measureCache()
			}
		}
	}

	private fun SettingsContent.Rows.audio() {
		val output = preferences.storedChoice(UserPreferences.audioBehaviour)
		choice(
			"audio-output",
			output,
			R.string.crackflix_settings_audio_output,
			AudioBehavior.entries,
			R.string.crackflix_settings_audio_output_detail,
			CrackflixIcons.AudioLines,
		)
		for (format in BitstreamAudioFormat.entries) choice(
			"passthrough-${format.name.lowercase()}",
			preferences.storedChoice(format.preference),
			PassthroughTitles.getValue(format),
			BitstreamAudioMode.entries,
			R.string.crackflix_settings_passthrough_detail,
			CrackflixIcons.Volume2,
			enabled = output.current == AudioBehavior.DIRECT_STREAM,
		)
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) toggle(
			"night-mode",
			preferences.stored(UserPreferences.audioNightMode),
			R.string.crackflix_settings_night_mode,
			R.string.crackflix_settings_night_mode_detail,
			CrackflixIcons.Moon,
		)
		toggle(
			"ffmpeg",
			preferences.stored(UserPreferences.preferExoPlayerFfmpeg),
			R.string.crackflix_settings_ffmpeg,
			R.string.crackflix_settings_ffmpeg_detail,
			CrackflixIcons.Cpu,
		)
	}

	override suspend fun load(update: () -> Unit) {
		measureCache()
		update()
	}

	private suspend fun measureCache() {
		cache = television.artworkCache()
	}

	private companion object {
		val PassthroughTitles = mapOf(
			BitstreamAudioFormat.AC3 to R.string.crackflix_settings_passthrough_ac3,
			BitstreamAudioFormat.EAC3 to R.string.crackflix_settings_passthrough_eac3,
			BitstreamAudioFormat.DTS to R.string.crackflix_settings_passthrough_dts,
			BitstreamAudioFormat.TRUEHD to R.string.crackflix_settings_passthrough_truehd,
		)
	}
}
