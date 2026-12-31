package app.crackflix.tv.library

import org.jellyfin.sdk.model.api.AudioSpatialFormat
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.VideoRangeType
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.util.Locale

/** The version that plays when nobody picks another one. The server lists the largest first, the player prefers that of the item. */
val BaseItemDto.defaultSource: MediaSourceInfo? get() = mediaSources?.run { firstOrNull { it.id?.toUUIDOrNull() == id } ?: firstOrNull() }

val MediaSourceInfo.videoStream: MediaStream? get() = mediaStreams?.firstOrNull { it.type == MediaStreamType.VIDEO }

/** The audio track that plays unless the user or the server prefers another one. */
val MediaSourceInfo.audioStream: MediaStream?
	get() {
		val tracks = mediaStreams.orEmpty().filter { it.type == MediaStreamType.AUDIO }
		return tracks.firstOrNull { it.index == defaultAudioStreamIndex } ?: tracks.firstOrNull { it.isDefault } ?: tracks.firstOrNull()
	}

/** Resolution and dynamic range: "1080p", "4K HDR10" or "4K Dolby Vision". Null when the size is unknown. */
val MediaStream.videoLabel: String?
	get() = resolutionLabel?.let { resolution -> listOfNotNull(resolution, dynamicRangeLabel).joinToString(" ") }

/** The nearest common resolution. Wide films are cropped in height and old ones in width, so either side can decide. */
@Suppress("MagicNumber")
val MediaStream.resolutionLabel: String?
	get() {
		val width = width ?: return null
		val height = height ?: return null
		val scan = if (isInterlaced) "i" else "p"
		return when {
			width <= 0 || height <= 0 -> null
			width > 5200 || height > 2900 -> "8K"
			width > 2600 || height > 1500 -> "4K"
			width > 2000 || height > 1100 -> "1440$scan"
			width > 1300 || height > 750 -> "1080$scan"
			width > 1030 || height > 600 -> "720$scan"
			height > 500 -> "576$scan"
			else -> "480$scan"
		}
	}

/** Null for standard dynamic range. */
val MediaStream.dynamicRangeLabel: String?
	get() = when (videoRangeType) {
		VideoRangeType.HDR10 -> "HDR10"
		VideoRangeType.HDR10_PLUS -> "HDR10+"
		VideoRangeType.HLG -> "HLG"
		VideoRangeType.DOVI,
		VideoRangeType.DOVI_WITH_HDR10,
		VideoRangeType.DOVI_WITH_HLG,
		VideoRangeType.DOVI_WITH_SDR,
		VideoRangeType.DOVI_WITH_EL,
		VideoRangeType.DOVI_WITH_HDR10_PLUS,
		VideoRangeType.DOVI_WITH_ELHDR10_PLUS,
		-> "Dolby Vision"

		VideoRangeType.SDR, VideoRangeType.UNKNOWN, VideoRangeType.DOVI_INVALID -> null
	}

/** Format and channels: "Dolby Atmos · 7.1", "EAC3 · 5.1". */
val MediaStream.audioLabel: String?
	get() = listOfNotNull(audioFormatLabel, channelsLabel).joinToString(" · ").ifEmpty { null }

val MediaStream.audioFormatLabel: String?
	get() {
		val profile = profile.orEmpty()
		return when {
			audioSpatialFormat == AudioSpatialFormat.DOLBY_ATMOS || profile.contains("Atmos", ignoreCase = true) -> "Dolby Atmos"
			audioSpatialFormat == AudioSpatialFormat.DTSX || profile.contains("DTS:X", ignoreCase = true) -> "DTS:X"
			profile.startsWith("DTS-HD", ignoreCase = true) -> profile.uppercase(Locale.ROOT)
			else -> codecLabel
		}
	}

/** Name of the codec as people know it. */
val MediaStream.codecLabel: String?
	get() = when (val codec = codec?.lowercase(Locale.ROOT)) {
		null, "" -> null
		"truehd" -> "TrueHD"
		"dca" -> "DTS"
		"opus" -> "Opus"
		"vorbis" -> "Vorbis"
		"h264" -> "H.264"
		"mpeg2video" -> "MPEG-2"
		"mpeg4" -> "MPEG-4"
		else -> if (codec.startsWith("pcm_")) "PCM" else codec.uppercase(Locale.ROOT)
	}

@Suppress("MagicNumber")
val MediaStream.channelsLabel: String?
	get() = when (val count = channels) {
		null, 0 -> null
		1 -> "1.0"
		2 -> "2.0"
		3 -> "2.1"
		6 -> "5.1"
		7 -> "6.1"
		8 -> "7.1"
		else -> "$count.0"
	}
