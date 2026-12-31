package app.crackflix.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RadialGradientShader
import androidx.compose.ui.graphics.ShaderBrush
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.px

/** The episode of the drawings, at 30:12 of 48:00. */
internal object PlayerFixtures {
	const val Minute = 60_000L
	const val Position = 30 * Minute + 12_000
	const val Duration = 48 * Minute

	val subtitles = SettingControl.Choices(
		options = listOf(
			Option("off", "Off"),
			Option("en-sdh", "English SDH", value = "PGS"),
			Option("en", "English", value = "SRT"),
			Option("nl", "Nederlands", value = "SRT"),
			Option("nl-forced", "Nederlands", detail = "Forced", value = "PGS"),
			Option("fr", "Français", value = "SRT"),
		),
		selected = "en-sdh",
	)

	val chapters = SettingControl.Choices(
		options = List(24) { Option("chapter-${it + 1}", "Chapter ${it + 1}", value = formatTime(it * 2 * Minute)) },
		selected = "chapter-16",
	)

	private val audio = SettingControl.Choices(
		options = listOf(
			Option("atmos", "English", detail = "TrueHD Atmos 7.1"),
			Option("commentary", "Director's commentary", detail = "AAC stereo"),
		),
		selected = "atmos",
	)

	private val quality = SettingControl.Choices(
		options = listOf(Option("original", "Original", value = "54 Mbps"), Option("20", "1080p", value = "20 Mbps")),
		selected = "original",
	)

	val settings = listOf(
		PlayerSettingRow(PlayerSetting.Subtitles, subtitles, "English SDH"),
		PlayerSettingRow(PlayerSetting.Audio, audio, "Atmos 7.1"),
		PlayerSettingRow(PlayerSetting.Quality, quality, "Original"),
		PlayerSettingRow(PlayerSetting.SubtitleDownload, SettingControl.Choices()),
		PlayerSettingRow(PlayerSetting.Stats, SettingControl.Switch(false)),
		PlayerSettingRow(PlayerSetting.Chapters, chapters),
	)

	/** The same settings while the statistics are shown. */
	val withStats = settings.map { if (it.setting == PlayerSetting.Stats) it.copy(control = SettingControl.Switch(true)) else it }

	val allSettings = settings + listOf(
		PlayerSettingRow(PlayerSetting.Speed, quality, "Normal"),
		PlayerSettingRow(PlayerSetting.Zoom, quality, "Fit"),
		PlayerSettingRow(PlayerSetting.SubtitleDelay, SettingControl.Stepper(), "+250 ms"),
		PlayerSettingRow(PlayerSetting.AudioDelay, SettingControl.Stepper(canDecrease = false), "0 ms"),
	)

	val upNext = UpNext(
		id = "e10",
		title = "The Islands",
		number = "E10",
		overview = "The crew follows the signal to a chain of islands that no chart mentions, and finds out who has been sending it.",
		art = Art(seed = "The Islands", hue = 205),
	)

	val intro = PlayerSegment("intro", SegmentKind.Intro)

	val stats = PlayerStats(
		facts = listOf(
			Fact("Backend", "EXO_PLAYER"),
			Fact("Play method", "DirectPlay"),
			Fact("Video decoder", "c2.android.hevc.decoder"),
			Fact("Audio decoder", "c2.android.aac.decoder"),
			Fact("Display mode", "3840x2160@60.000fps, id=1"),
			Fact("Bitrate", "54.2 Mbps"),
			Fact("Bitrate (est)", "53.8 Mbps"),
			Fact("Dropped frames", "0"),
			Fact("Memory", "148.21 MiB / 512.00 MiB"),
			Fact("Buffer", "18.4 s ahead"),
		),
		tracks = listOf(
			TrackStats("VIDEO", "hvc1.2.4.L153", "res=3840x2160", selected = true),
			TrackStats("AUDIO", "mp4a.40.2", "channels=8, lang=eng", selected = true),
			TrackStats("TEXT", "application/pgs", "lang=eng, sdh"),
		),
	)

	val state = PlayerState(
		title = "Drift",
		subtitle = "S04 E09",
		logo = Art(seed = "Drift"),
		chips = listOf(
			MetaChip.Label("4K HDR10", ChipTone.Cyan),
			MetaChip.Label("Dolby Atmos · 7.1", ChipTone.Violet),
			MetaChip.Label("Direct play · 54 Mbps", ChipTone.Green),
		),
		hasPrevious = true,
		hasNext = true,
		settings = settings,
	)
}

/** Stands in for the video, in the colours of the drawings. */
@Composable
internal fun FakeVideo(content: @Composable () -> Unit) {
	val glow = object : ShaderBrush() {
		override fun createShader(size: Size) = RadialGradientShader(
			center = Offset(size.width * .44f, size.height * .34f),
			radius = size.width * .95f,
			colors = listOf(Color(0xFF1E3A52), Color(0xFF111C2C), Color(0xFF05070C)),
			colorStops = listOf(0f, .46f, 1f),
		)
	}
	val base: Brush = glow
	Box(Modifier.fillMaxSize().background(base).background(rememberStripes(14.px, alpha = .028f))) { content() }
}
