package app.crackflix.tv.player

import app.crackflix.tv.item.ItemText
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.audioFormatLabel
import app.crackflix.tv.library.audioLabel
import app.crackflix.tv.library.audioStream
import app.crackflix.tv.library.channelsLabel
import app.crackflix.tv.library.codecLabel
import app.crackflix.tv.library.videoLabel
import app.crackflix.tv.library.videoStream
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.player.PlayerSetting
import app.crackflix.tv.ui.player.PlayerSettingRow
import app.crackflix.tv.ui.player.PlayerState
import app.crackflix.tv.ui.player.PlayerStats
import app.crackflix.tv.ui.player.SettingControl
import app.crackflix.tv.ui.player.TrackStats
import app.crackflix.tv.ui.player.UpNext
import app.crackflix.tv.ui.theme.ChipTone
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.playback.VideoSpeedController
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.RemoteSubtitleInfo
import org.jellyfin.sdk.model.extensions.ticks
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** Describes what plays, and what can be changed about it, for the overlay of the player. */
class PlayerMapper(
	private val strings: Strings,
	private val text: MediaText,
	private val itemText: ItemText,
	private val art: ItemArt,
	private val preferences: PlayerPreferences,
) {
	/** The player while [item] is loaded, before anything is known about its stream. */
	fun opening(item: BaseItemDto): PlayerState {
		val isEpisode = item.type == BaseItemKind.EPISODE
		return PlayerState(
			title = (if (isEpisode) item.seriesName else null) ?: item.name.orEmpty(),
			subtitle = if (isEpisode) dotted(text.episode(item.parentIndexNumber, item.indexNumber, item.indexNumberEnd), item.name) else null,
			logo = art.logo(item),
			backdrop = art.backdrop(item),
			chapterMarks = item.chapters.orEmpty().map { it.startPositionTicks.ticks.inWholeMilliseconds }.filter { it > 0 },
			seekBack = preferences.skipBack,
			seekForward = preferences.skipForward,
		)
	}

	/** "4K HDR10", "Dolby Atmos · 7.1", "Direct play · 54 Mbps" */
	fun chips(playback: Playback): List<MetaChip.Label> {
		val source = playback.source ?: return emptyList()
		val audio = source.audio.find { it.index == playback.audioTrack } ?: source.audioStream
		return listOfNotNull(
			source.videoStream?.videoLabel?.let(MetaChip::video),
			audio?.audioLabel?.let(MetaChip::audio),
			playback.method?.let { method ->
				val isConverted = method == PlayMethod.TRANSCODE
				// The server decides about the bitrate of what it converts, and does not say.
				val bitrate = source.bitrate?.takeIf { it > 0 && !isConverted }?.let(itemText::bitrate)
				MetaChip.Label(dotted(label(method), bitrate).orEmpty(), if (isConverted) ChipTone.Amber else ChipTone.Green)
			},
		)
	}

	/** Everything that can be changed about [playback], with [search] for subtitles unless the profile may not do that. */
	fun settings(playback: Playback, search: SettingControl.Choices?, showsStats: Boolean): List<PlayerSettingRow> {
		val source = playback.source ?: return emptyList()
		return listOfNotNull(
			subtitles(source, playback.subtitleTrack),
			audio(source, playback.audioTrack),
			quality(source),
			speed(playback.speed),
			zoom(playback.zoom),
			search?.let { PlayerSettingRow(PlayerSetting.SubtitleDownload, it) },
			PlayerSettingRow(PlayerSetting.Stats, SettingControl.Switch(showsStats)),
			chapters(playback),
		)
	}

	private fun subtitles(source: MediaSourceInfo, selected: Int?): PlayerSettingRow? {
		val tracks = source.subtitles
		if (tracks.isEmpty()) return null
		val off = strings[R.string.crackflix_playback_off]
		val options = tracks.mapIndexed { index, track ->
			val name = name(track, index)
			Option(
				id = track.index.toString(),
				label = if (track.isHearingImpaired) "$name ${strings[R.string.crackflix_playback_sdh]}" else name,
				detail = dotted(
					track.title?.takeUnless { it.equals(name, ignoreCase = true) },
					strings[R.string.crackflix_playback_forced].takeIf { track.isForced },
					strings[R.string.crackflix_playback_external].takeIf { track.isExternal },
				),
				value = track.subtitleFormat,
			)
		}
		return choices(PlayerSetting.Subtitles, listOf(Option(NoTrack, off)) + options, (selected ?: NoTrack).toString())
	}

	private fun audio(source: MediaSourceInfo, selected: Int?): PlayerSettingRow? {
		val tracks = source.audio
		if (tracks.isEmpty()) return null
		val options = tracks.mapIndexed { index, track ->
			val name = name(track, index)
			val format = listOfNotNull(track.audioFormatLabel, track.channelsLabel).joinToString(" ").ifEmpty { null }
			Option(track.index.toString(), name, dotted(track.title?.takeUnless { it.equals(name, ignoreCase = true) }, format))
		}
		val current = tracks.find { it.index == selected } ?: source.audioStream
		return choices(PlayerSetting.Audio, options, current?.index?.toString())
	}

	/**
	 * The limits that make a difference for this file. Everything above its own bitrate leaves it as it is, so those are one choice:
	 * the limit in force if it is one of them. Otherwise it is one that suits later files too, or at least the lowest that is enough.
	 */
	private fun quality(source: MediaSourceInfo): PlayerSettingRow {
		val limit = preferences.maxBitrate
		val bitrate = source.bitrate?.takeIf { it > 0 }
		val (reduced, enough) = preferences.bitrates.partition { bitrate != null && it.toDouble() * Mega < bitrate }
		val options = if (bitrate == null || enough.isEmpty()) {
			preferences.bitrates.map { Option(it, itemText.bitrateLimit(it)) }
		} else {
			val original = Option(
				id = (listOf(limit) + preferences.fallbackBitrates).find { it in enough } ?: enough.last(),
				label = strings[R.string.crackflix_playback_original],
				value = itemText.bitrate(bitrate),
			)
			listOf(original) + reduced.map { Option(it, itemText.bitrateLimit(it)) }
		}
		return choices(PlayerSetting.Quality, options, limit)
	}

	private fun speed(selected: Float): PlayerSettingRow {
		val options = VideoSpeedController.SpeedSteps.entries.map { step ->
			val number = "%.2f".format(Locale.getDefault(), step.speed).trimEnd('0').trimEnd('.', ',')
			val isNormal = step.speed == 1f
			Option(
				id = step.speed.toString(),
				label = if (isNormal) strings[R.string.crackflix_playback_normal] else strings[R.string.crackflix_playback_times, number],
			)
		}
		return choices(PlayerSetting.Speed, options, selected.toString())
	}

	private fun zoom(selected: ZoomMode): PlayerSettingRow =
		choices(PlayerSetting.Zoom, ZoomMode.entries.map { Option(it.name, strings[it.nameRes]) }, selected.name)

	/** The chapter that plays is only right at the moment the list is opened. */
	private fun chapters(playback: Playback): PlayerSettingRow? {
		val chapters = playback.item?.chapters.orEmpty()
		if (chapters.size < 2 || !playback.canSeek) return null
		val starts = chapters.map { it.startPositionTicks.ticks }
		val options = chapters.mapIndexed { index, chapter ->
			Option(
				id = starts[index].inWholeMilliseconds.toString(),
				label = chapter.name?.takeIf { it.isNotBlank() } ?: strings[R.string.crackflix_playback_chapter, index + 1],
				value = timestamp(starts[index]),
			)
		}
		val current = starts.lastOrNull { it <= playback.position.milliseconds } ?: starts.first()
		return PlayerSettingRow(PlayerSetting.Chapters, SettingControl.Choices(options, current.inWholeMilliseconds.toString()))
	}

	private fun choices(setting: PlayerSetting, options: List<Option>, selected: String?) =
		PlayerSettingRow(setting, SettingControl.Choices(options, selected), value = options.find { it.id == selected }?.label)

	/** The language of a track. What the file calls it only counts when it has none, because that is often about the format. */
	private fun name(track: MediaStream, index: Int): String = itemText.language(track.language)
		?: track.title?.takeIf { it.isNotBlank() }
		?: strings[R.string.crackflix_playback_track, index + 1]

	fun upNext(item: BaseItemDto) = UpNext(
		id = item.id.toString(),
		title = item.name.orEmpty(),
		number = itemText.shortNumber(item),
		overview = item.overview?.takeIf { preferences.showsNextDetails },
		art = if (preferences.showsNextDetails) art.landscape(item) else null,
	)

	/** What a search for subtitles found. */
	fun found(subtitles: List<RemoteSubtitleInfo>): SettingControl.Choices {
		if (subtitles.isEmpty()) {
			return problem(R.string.crackflix_playback_nothing_found, R.string.crackflix_playback_nothing_found_message, NoticeKind.NoResults)
		}
		return SettingControl.Choices(
			subtitles.mapNotNull { found ->
				val isTranslated = found.machineTranslated == true || found.aiTranslated == true
				Option(
					id = found.id ?: return@mapNotNull null,
					label = found.name ?: found.providerName ?: return@mapNotNull null,
					detail = dotted(
						strings[R.string.crackflix_playback_exact_match].takeIf { found.isHashMatch == true },
						itemText.language(found.threeLetterIsoLanguageName),
						strings[R.string.crackflix_playback_forced].takeIf { found.forced == true },
						strings[R.string.crackflix_playback_sdh].takeIf { found.hearingImpaired == true },
						strings[R.string.crackflix_playback_machine_translated].takeIf { isTranslated },
						found.downloadCount?.takeIf { it > 0 }?.let { strings.quantity(R.plurals.crackflix_playback_downloads, it) },
						found.providerName,
					),
					value = found.format?.uppercase(Locale.ROOT),
				)
			},
		)
	}

	fun searchFailed() =
		problem(R.string.crackflix_playback_search_failed, R.string.crackflix_playback_search_failed_message, NoticeKind.Error, canRetry = true)

	fun addFailed() =
		problem(R.string.crackflix_playback_add_failed, R.string.crackflix_playback_add_failed_message, NoticeKind.Error, canRetry = true)

	fun addedLater() = problem(R.string.crackflix_playback_added, R.string.crackflix_playback_added_message, NoticeKind.Empty)

	private fun problem(title: Int, message: Int, kind: NoticeKind, canRetry: Boolean = false) = SettingControl.Choices(
		notice = Notice(kind, strings[title], strings[message], if (canRetry) strings[R.string.crackflix_retry] else null),
	)

	fun stats(playback: Playback): PlayerStats {
		val statistics = playback.statistics()
		fun fact(label: Int, value: String?) = value?.let { Fact(strings[label], it) }
		return PlayerStats(
			facts = listOfNotNull(
				fact(R.string.crackflix_playback_backend, "ExoPlayer"),
				fact(R.string.crackflix_playback_method, playback.method?.let(::label)),
				fact(R.string.crackflix_playback_video_decoder, statistics.videoDecoder),
				fact(R.string.crackflix_playback_audio_decoder, statistics.audioDecoder),
				fact(R.string.crackflix_playback_display_mode, statistics.displayMode),
				fact(R.string.crackflix_playback_bitrate, playback.source?.bitrate?.takeIf { it > 0 }?.let(itemText::bitrate)),
				fact(
					R.string.crackflix_playback_bandwidth,
					statistics.bandwidth?.let { itemText.bitrate(it.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()) },
				),
				fact(R.string.crackflix_playback_dropped, statistics.droppedFrames.toString()),
				fact(
					R.string.crackflix_playback_memory,
					strings[R.string.crackflix_playback_memory_of, itemText.size(statistics.memoryUsed), itemText.size(statistics.memoryLimit)],
				),
				fact(R.string.crackflix_playback_buffer, strings[R.string.crackflix_playback_buffer_ahead, seconds(statistics.bufferAhead)]),
			),
			// The tracks in use, and as many others as fit.
			tracks = statistics.tracks.sortedByDescending { it.isSelected }.take(MaxTracks)
				.map { TrackStats(it.type, it.codec, it.labels, it.isSelected) },
		)
	}

	fun failure() = Notice(
		NoticeKind.Error,
		strings[R.string.crackflix_playback_failed],
		strings[R.string.crackflix_playback_failed_message],
		strings[R.string.crackflix_retry],
	)

	fun slow() = Notice(
		NoticeKind.Offline,
		strings[R.string.crackflix_playback_slow],
		strings[R.string.crackflix_playback_slow_message],
		strings[R.string.crackflix_retry],
	)

	private fun label(method: PlayMethod) = strings[
		when (method) {
			PlayMethod.DIRECT_PLAY -> R.string.crackflix_item_direct_play
			PlayMethod.DIRECT_STREAM -> R.string.crackflix_item_direct_stream
			PlayMethod.TRANSCODE -> R.string.crackflix_item_transcode
		},
	]

	private fun seconds(milliseconds: Long) = "%.1f".format(Locale.getDefault(), milliseconds / 1e3)

	/** "1:02:45" */
	private fun timestamp(time: Duration) = time.toComponents { hours, minutes, seconds, _ ->
		if (hours > 0) "%d:%02d:%02d".format(Locale.ROOT, hours, minutes, seconds) else "%d:%02d".format(Locale.ROOT, minutes, seconds)
	}

	companion object {
		/** Stands for no subtitles, in place of the number of a track. */
		const val NoTrack = "-1"
		private const val Mega = 1e6
		private const val MaxTracks = 6
	}
}

private val MediaSourceInfo.audio get() = mediaStreams.orEmpty().filter { it.type == MediaStreamType.AUDIO }

/** "SRT", as people know the format rather than how decoders call it. */
private val MediaStream.subtitleFormat: String?
	get() = when (val codec = codec?.lowercase(Locale.ROOT)) {
		"subrip" -> "SRT"
		"pgssub", "hdmv_pgs_subtitle" -> "PGS"
		"dvdsub", "dvd_subtitle" -> "VobSub"
		"dvbsub", "dvb_subtitle" -> "DVB"
		"webvtt" -> "VTT"
		"mov_text" -> "TX3G"
		"ssa" -> "ASS"
		else -> codecLabel ?: codec
	}
