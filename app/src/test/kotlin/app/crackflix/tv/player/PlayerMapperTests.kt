package app.crackflix.tv.player

import app.crackflix.tv.episode
import app.crackflix.tv.item
import app.crackflix.tv.item.source
import app.crackflix.tv.item.stream
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.player.PlayerSetting
import app.crackflix.tv.ui.player.SettingControl
import app.crackflix.tv.ui.theme.ChipTone
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.RemoteSubtitleInfo
import java.time.LocalDateTime
import java.util.Locale

class PlayerMapperTests : FunSpec({
	val default = Locale.getDefault()
	beforeSpec { Locale.setDefault(Locale.US) }
	afterSpec { Locale.setDefault(default) }

	val preferences = FakePlayerPreferences()
	val mapper = playerMapper(preferences)
	val video = stream(MediaStreamType.VIDEO, "hevc").copy(width = 3840, height = 2160)
	val english = stream(MediaStreamType.AUDIO, "eac3", "eng", channels = 6, index = 1)
	val dutch = stream(MediaStreamType.AUDIO, "aac", "dut", channels = 2, index = 2)
	val file = source(1, streams = listOf(video, english, dutch))
	val movie = item(1, BaseItemKind.MOVIE, name = "Tidelands").copy(mediaSources = listOf(file))

	fun rows(playback: FakePlayback) = mapper.settings(playback, search = null, showsStats = false)
	fun options(playback: FakePlayback, setting: PlayerSetting) =
		(rows(playback).first { it.setting == setting }.control as SettingControl.Choices)

	context("the title") {
		test("an episode is known by its series") {
			val state = mapper.opening(episode(1, series = 9, season = 4, episode = 9, name = "Drift"))
			state.title shouldBe "Series 9"
			state.subtitle shouldBe "S04 E09 · Drift"
		}

		test("a movie by its own name") {
			val state = mapper.opening(movie)
			state.title shouldBe "Tidelands"
			state.subtitle.shouldBeNull()
		}

		test("an episode without a series still has a title") {
			mapper.opening(episode(1, series = 9, season = 4, episode = 9, name = "Drift").copy(seriesName = null)).title shouldBe "Drift"
		}

		test("the first chapter has no mark, since it is where the video starts") {
			val chapters = listOf(0L, 600_000_000L, 1_200_000_000L).map { ChapterInfo(it, imageDateModified = LocalDateTime.MIN) }
			mapper.opening(movie.copy(chapters = chapters)).chapterMarks shouldContainExactly listOf(60_000L, 120_000L)
		}
	}

	context("chips") {
		test("they describe the sound that plays") {
			val playback = FakePlayback(movie)
			mapper.chips(playback).map { it.text } shouldContainExactly listOf("4K", "EAC3 · 5.1", "Direct play · 24 Mbps")
			playback.audioTrack = 2
			mapper.chips(playback)[1].text shouldBe "AAC · 2.0"
		}

		test("a number that belongs to a picture is not taken for sound") {
			mapper.chips(FakePlayback(movie).apply { audioTrack = 0 })[1].text shouldBe "EAC3 · 5.1"
		}

		test("the bitrate of something that is converted is unknown") {
			val chip = mapper.chips(FakePlayback(movie).apply { method = PlayMethod.TRANSCODE }).last()
			chip.text shouldBe "Transcoding"
			chip.tone shouldBe ChipTone.Amber
		}

		test("without a stream there are none") {
			mapper.chips(FakePlayback(movie.copy(mediaSources = null))).shouldBeEmpty()
		}
	}

	context("tracks") {
		test("they are named after their language, with what tells them apart") {
			val subtitles = listOf(
				stream(MediaStreamType.SUBTITLE, "subrip", "eng", index = 3),
				stream(MediaStreamType.SUBTITLE, "pgssub", "eng", index = 4).copy(isHearingImpaired = true, title = "English"),
				stream(MediaStreamType.SUBTITLE, "ass", "fre", index = 5).copy(isForced = true, isExternal = true, title = "Signs"),
				stream(MediaStreamType.SUBTITLE, "webvtt", index = 6),
			)
			val playback = FakePlayback(movie.copy(mediaSources = listOf(source(1, streams = subtitles)))).apply { subtitleTrack = 4 }
			val row = rows(playback).first()
			row.setting shouldBe PlayerSetting.Subtitles
			row.value shouldBe "English SDH"
			options(playback, PlayerSetting.Subtitles).selected shouldBe "4"
			options(playback, PlayerSetting.Subtitles).options shouldContainExactly listOf(
				Option("-1", "Off"),
				Option("3", "English", value = "SRT"),
				Option("4", "English SDH", value = "PGS"),
				Option("5", "French", "Signs · Forced · External", "ASS"),
				Option("6", "Track 4", value = "VTT"),
			)
			// No sound, so there is nothing to choose either.
			rows(playback).none { it.setting == PlayerSetting.Audio } shouldBe true
		}

		test("the sound that plays is the first one until the player says otherwise") {
			val playback = FakePlayback(movie)
			options(playback, PlayerSetting.Audio).selected shouldBe "1"
			options(playback, PlayerSetting.Audio).options.map { it.label } shouldContainExactly listOf("English", "Dutch")
			rows(playback).none { it.setting == PlayerSetting.Subtitles } shouldBe true
		}
	}

	context("quality") {
		test("every limit above the bitrate of the file is the original") {
			preferences.maxBitrate = "100"
			options(FakePlayback(movie), PlayerSetting.Quality) shouldBe SettingControl.Choices(
				listOf(
					Option("100", "Original", value = "24 Mbps"),
					Option("20", "20 Mbps"),
					Option("10", "10 Mbps"),
					Option("5", "5 Mbps"),
					Option("0.72", "720 kbps"),
				),
				"100",
			)
		}

		test("the original lifts a limit that is too low to one that suits other files too") {
			preferences.maxBitrate = "5"
			preferences.fallbackBitrates = listOf("20", "200", "100")
			val quality = options(FakePlayback(movie), PlayerSetting.Quality)
			quality.selected shouldBe "5"
			quality.options.first() shouldBe Option("200", "Original", value = "24 Mbps")
			preferences.fallbackBitrates = listOf("20")
			options(FakePlayback(movie), PlayerSetting.Quality).options.first().id shouldBe "100"
			preferences.maxBitrate = "100"
		}

		test("a file nobody knows the bitrate of can have every limit") {
			val unknown = FakePlayback(movie.copy(mediaSources = listOf(file.copy(bitrate = null))))
			options(unknown, PlayerSetting.Quality).options.map { it.id } shouldContainExactly preferences.bitrates
			val huge = FakePlayback(movie.copy(mediaSources = listOf(file.copy(bitrate = 400_000_000))))
			options(huge, PlayerSetting.Quality).options.map { it.id } shouldContainExactly preferences.bitrates
		}
	}

	context("speed, picture and chapters") {
		test("the normal speed has a name") {
			val speeds = options(FakePlayback(movie), PlayerSetting.Speed)
			speeds.selected shouldBe "1.0"
			speeds.options.map { it.label } shouldContainExactly listOf("0.25×", "0.5×", "0.75×", "Normal", "1.25×", "1.5×", "1.75×", "2×")
		}

		test("chapters without a name get a number") {
			val chapters = listOf(0L to "Opening", 37_650_000_000L to " ")
				.map { (start, name) -> ChapterInfo(start, name, imageDateModified = LocalDateTime.MIN) }
			val playback = FakePlayback(movie.copy(chapters = chapters)).apply { position = 1_000 }
			options(playback, PlayerSetting.Chapters) shouldBe SettingControl.Choices(
				listOf(Option("0", "Opening", value = "0:00"), Option("3765000", "Chapter 2", value = "1:02:45")),
				"0",
			)
			playback.canSeek = false
			rows(playback).none { it.setting == PlayerSetting.Chapters } shouldBe true
		}
	}

	context("the next episode") {
		val next = episode(2, series = 9, season = 4, episode = 10, name = "The Islands").copy(overview = "They land.")

		test("it has what the settings ask for") {
			mapper.upNext(next).overview shouldBe "They land."
			mapper.upNext(next).art.shouldNotBeNull()
			val short = playerMapper(FakePlayerPreferences().apply { showsNextDetails = false }).upNext(next)
			short.title shouldBe "The Islands"
			short.number shouldBe "E10"
			short.overview.shouldBeNull()
			short.art.shouldBeNull()
		}
	}

	context("subtitles from the internet") {
		test("what helps to pick one comes first") {
			val found = RemoteSubtitleInfo(
				id = "1",
				name = "Tidelands.2160p",
				providerName = "OpenSubtitles",
				threeLetterIsoLanguageName = "eng",
				format = "srt",
				downloadCount = 1200,
				isHashMatch = true,
				forced = true,
				hearingImpaired = true,
				aiTranslated = true,
			)
			val options = mapper.found(listOf(found, found.copy(id = null), found.copy(id = "2", name = null))).options
			options.map { it.id to it.label } shouldContainExactly listOf("1" to "Tidelands.2160p", "2" to "OpenSubtitles")
			mapper.found(listOf(found)).options.single().detail shouldBe
				"Made for this file · English · Forced · SDH · Machine translated · 1200 downloads · OpenSubtitles"
		}
	}

	context("statistics") {
		test("only what is known is there") {
			val playback = FakePlayback(movie).apply {
				statistics = PlaybackStatistics(
					videoDecoder = "c2.hevc.decoder",
					bandwidth = 87_400_000,
					droppedFrames = 3,
					memoryUsed = 120_000_000,
					memoryLimit = 512_000_000,
					bufferAhead = 31_540,
				)
			}
			mapper.stats(playback).facts.associate { it.label to it.value } shouldBe mapOf(
				"Backend" to "ExoPlayer",
				"Play method" to "Direct play",
				"Video decoder" to "c2.hevc.decoder",
				"Bitrate" to "24 Mbps",
				"Network (est)" to "87 Mbps",
				"Dropped frames" to "3",
				"Memory" to "120 MB / 512 MB",
				"Buffer" to "31.5 s ahead",
			)
		}

		test("the tracks in use come before the others") {
			val tracks = (1..8).map { PlaybackStatistics.Track("Audio", "codec $it", labels = null, isSelected = it == 8) }
			val playback = FakePlayback(movie).apply { statistics = PlaybackStatistics(tracks = tracks) }
			mapper.stats(playback).tracks.map { it.codec } shouldContainExactly listOf("codec 8") + (1..5).map { "codec $it" }
		}
	}
})
