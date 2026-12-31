package app.crackflix.tv.library

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.AudioSpatialFormat
import org.jellyfin.sdk.model.api.MediaStream
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.VideoRange
import org.jellyfin.sdk.model.api.VideoRangeType

class MediaFormatsTests : FunSpec({
	fun stream(
		type: MediaStreamType,
		codec: String? = null,
		profile: String? = null,
		channels: Int? = null,
		width: Int? = null,
		height: Int? = null,
		range: VideoRangeType = VideoRangeType.SDR,
		spatial: AudioSpatialFormat = AudioSpatialFormat.NONE,
		interlaced: Boolean = false,
	) = MediaStream(
		type = type,
		codec = codec,
		profile = profile,
		channels = channels,
		width = width,
		height = height,
		videoRange = VideoRange.UNKNOWN,
		videoRangeType = range,
		audioSpatialFormat = spatial,
		isInterlaced = interlaced,
		isDefault = false,
		isForced = false,
		isHearingImpaired = false,
		index = 0,
		isExternal = false,
		isTextSubtitleStream = false,
		supportsExternalStream = false,
	)

	fun video(width: Int?, height: Int?, range: VideoRangeType = VideoRangeType.SDR, interlaced: Boolean = false) =
		stream(MediaStreamType.VIDEO, width = width, height = height, range = range, interlaced = interlaced)

	fun audio(codec: String?, channels: Int?, profile: String? = null, spatial: AudioSpatialFormat = AudioSpatialFormat.NONE) =
		stream(MediaStreamType.AUDIO, codec = codec, channels = channels, profile = profile, spatial = spatial)

	test("cropped pictures keep the name of the format they come from") {
		video(3840, 2160).videoLabel shouldBe "4K"
		video(3840, 1600).videoLabel shouldBe "4K"
		video(1920, 800).videoLabel shouldBe "1080p"
		video(1440, 1080).videoLabel shouldBe "1080p"
		video(1280, 544).videoLabel shouldBe "720p"
		video(960, 720).videoLabel shouldBe "720p"
		video(720, 576).videoLabel shouldBe "576p"
		video(640, 480).videoLabel shouldBe "480p"
		video(1920, 1080, interlaced = true).videoLabel shouldBe "1080i"
	}

	test("nothing is claimed about a picture of unknown size") {
		video(null, null, VideoRangeType.HDR10).videoLabel shouldBe null
		video(0, 0).videoLabel shouldBe null
	}

	test("the dynamic range is named when it is not standard") {
		video(3840, 2160, VideoRangeType.HDR10).videoLabel shouldBe "4K HDR10"
		video(3840, 2160, VideoRangeType.DOVI_WITH_HDR10).videoLabel shouldBe "4K Dolby Vision"
		video(3840, 2160, VideoRangeType.HDR10_PLUS).videoLabel shouldBe "4K HDR10+"
		video(3840, 2160, VideoRangeType.UNKNOWN).videoLabel shouldBe "4K"
	}

	test("audio is named by its format and channels") {
		audio("truehd", 8, spatial = AudioSpatialFormat.DOLBY_ATMOS).audioLabel shouldBe "Dolby Atmos · 7.1"
		audio("eac3", 6, "Dolby Digital Plus + Dolby Atmos").audioLabel shouldBe "Dolby Atmos · 5.1"
		audio("dts", 6, "DTS-HD MA").audioLabel shouldBe "DTS-HD MA · 5.1"
		audio("aac", 2).audioLabel shouldBe "AAC · 2.0"
		audio("pcm_s24le", 2).audioLabel shouldBe "PCM · 2.0"
		audio(null, null).audioLabel shouldBe null
	}
})
