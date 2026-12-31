package app.crackflix.tv.player

import app.crackflix.tv.episode
import app.crackflix.tv.item
import app.crackflix.tv.item.source
import app.crackflix.tv.item.stream
import app.crackflix.tv.offline
import app.crackflix.tv.ui.player.PlayerSegment
import app.crackflix.tv.ui.player.PlayerSetting
import app.crackflix.tv.ui.player.PlayerStatus
import app.crackflix.tv.ui.player.SegmentKind
import app.crackflix.tv.ui.player.SettingControl
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.androidtv.preference.constant.ZoomMode
import org.jellyfin.androidtv.ui.playback.segment.MediaSegmentAction
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ChapterInfo
import org.jellyfin.sdk.model.api.MediaSegmentDto
import org.jellyfin.sdk.model.api.MediaSegmentType
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.RemoteSubtitleInfo
import java.time.LocalDateTime
import java.util.UUID
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

class PlayerSessionTests : FunSpec({
	val file = source(
		number = 1,
		streams = listOf(
			stream(MediaStreamType.AUDIO, "eac3", "eng", channels = 6, index = 1),
			stream(MediaStreamType.AUDIO, "aac", "dut", channels = 2, index = 2),
			stream(MediaStreamType.SUBTITLE, "subrip", "eng", index = 3),
		),
	)
	val current = episode(1, series = 9, season = 4, episode = 9, name = "Drift").copy(mediaSources = listOf(file))
	val following = episode(2, series = 9, season = 4, episode = 10, name = "The Islands").copy(mediaSources = listOf(source(number = 2)))

	class Player(private val test: TestScope, item: BaseItemDto = current, parts: suspend (UUID) -> List<MediaSegmentDto> = { emptyList() }) {
		val preferences = FakePlayerPreferences()
		val playback = FakePlayback(item).apply {
			next = following
			duration = 48.minutes.inWholeMilliseconds
		}
		val host = FakeHost()
		val segments = FakeSegments(parts)
		val subtitles = FakeSubtitleSearch()
		val session = PlayerSession(
			playback,
			host,
			playerMapper(preferences),
			preferences,
			segments,
			subtitles,
			thumbnails = { _, _, _ -> null },
			test.backgroundScope,
		)
		val state get() = session.state.value
		val actions get() = session.actions

		/** Playback has got to [seconds]. */
		fun at(seconds: Int) = apply {
			playback.position = seconds * 1_000L
			session.onProgress()
			test.runCurrent()
		}

		/** The controller has moved to the next item, as it does before it says that one is over. */
		fun finish(askToContinue: Boolean = false) {
			playback.item = following
			playback.next = null
			playback.hasStarted = false
			session.onFinished(askToContinue)
			test.runCurrent()
		}

		fun choices(setting: PlayerSetting) = state.settings.first { it.setting == setting }.control as SettingControl.Choices
	}

	context("what plays") {
		test("the title is there before the picture") {
			runTest {
				val player = Player(this)
				player.playback.hasStarted = false
				player.session.onPlaybackChanged()
				player.state.title shouldBe "Series 9"
				player.state.subtitle shouldBe "S04 E09 · Drift"
				player.state.status shouldBe PlayerStatus.Loading

				player.playback.hasStarted = true
				player.at(1).state.status shouldBe PlayerStatus.Ready
				player.state.hasNext shouldBe true
				player.state.hasPrevious shouldBe false
				player.session.timeline.position() shouldBe 1_000
				player.session.timeline.duration() shouldBe 48 * 60_000
			}
		}

		test("a picture that stands still says so, unless it was paused") {
			runTest {
				val player = Player(this).at(5)
				player.playback.isStalled = true
				player.session.onPlaybackChanged()
				player.state.status shouldBe PlayerStatus.Buffering
				player.playback.isPaused = true
				player.session.onPlaybackChanged()
				player.state.status shouldBe PlayerStatus.Ready
				player.state.isPaused shouldBe true
			}
		}

		test("a start that takes long is mentioned until it succeeds") {
			runTest {
				val player = Player(this)
				player.playback.hasStarted = false
				player.session.onPlaybackChanged()
				advanceTimeBy(44.seconds)
				player.state.failure.shouldBeNull()
				advanceTimeBy(2.seconds)
				player.state.failure?.title shouldBe "This is taking a while"
				player.playback.hasStarted = true
				player.at(1).state.failure.shouldBeNull()
			}
		}

		test("a start that takes long says nothing about the next item") {
			runTest {
				val player = Player(this).apply { playback.hasStarted = false }.at(0)
				advanceTimeBy(46.seconds)
				player.state.failure.shouldNotBeNull()
				player.playback.item = following
				player.at(0).state.failure.shouldBeNull()
				advanceTimeBy(46.seconds)
				player.state.failure.shouldNotBeNull()
			}
		}

		test("a failure stays, and another attempt starts where it happened") {
			runTest {
				val player = Player(this).at(600)
				player.session.onFailed()
				player.state.failure?.title shouldBe "Playback failed"
				player.session.onPlaybackChanged()
				player.state.failure.shouldNotBeNull()
				player.actions.onRetry()
				player.host.calls shouldContainExactly listOf("open 600000")
			}
		}
	}

	context("moving") {
		test("only the last of several moves follows the one under way") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onSeek(20_000)
				player.actions.onSeek(30_000)
				player.actions.onSeek(40_000)
				player.playback.calls shouldContainExactly listOf("seek 20000")
				player.at(20).playback.calls shouldContainExactly listOf("seek 20000", "seek 40000")
				player.at(40).at(41).playback.calls shouldContainExactly listOf("seek 20000", "seek 40000")
			}
		}

		test("a move that is ignored is made once more") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onSeek(60_000)
				player.at(5).playback.calls shouldContainExactly listOf("seek 60000", "seek 60000")
				player.at(5).at(6).playback.calls shouldContainExactly listOf("seek 60000", "seek 60000")
			}
		}

		test("a move that waits for another gets going when that was paused") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onSeek(20_000)
				player.playback.isPaused = true
				player.actions.onSeek(30_000)
				player.playback.calls shouldContainExactly listOf("seek 20000", "play")
			}
		}

		test("the moves of one item are not made in the next") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onSeek(20_000)
				player.actions.onSeek(30_000)
				player.playback.item = following
				player.at(0).at(1).playback.calls shouldContainExactly listOf("seek 20000")
				player.state.subtitle shouldBe "S04 E10 · The Islands"
			}
		}
	}

	context("parts to skip") {
		val intro = segment(MediaSegmentType.INTRO, 10.seconds, 100.seconds)

		test("an intro can be skipped while it plays") {
			runTest {
				val player = Player(this) { listOf(intro) }
				player.at(1).state.segment.shouldBeNull()
				player.at(10).state.segment shouldBe PlayerSegment(intro.id.toString(), SegmentKind.Intro)
				player.actions.onSkip(player.state.segment!!)
				player.playback.calls shouldContainExactly listOf("skip to 100000")
				// The last second is not worth asking for.
				player.at(99).state.segment.shouldBeNull()
				player.at(100).state.segment.shouldBeNull()
			}
		}

		test("nothing is offered for parts that are skipped anyway or left alone") {
			runTest {
				for (action in listOf(MediaSegmentAction.SKIP, MediaSegmentAction.NOTHING)) {
					val player = Player(this) { listOf(intro) }
					player.segments.actions[MediaSegmentType.INTRO] = action
					player.at(1).at(20).state.segment.shouldBeNull()
				}
			}
		}

		test("parts of an earlier item do not turn up in the next") {
			runTest {
				val answer = CompletableDeferred<List<MediaSegmentDto>>()
				val player = Player(this) { id ->
					if (id != current.id) emptyList()
					// The way the real one deals with being cancelled.
					else runCatching { answer.await() }.getOrDefault(listOf(intro))
				}
				player.at(1)
				player.playback.item = following
				player.at(20)
				answer.complete(listOf(intro))
				player.at(21).state.segment.shouldBeNull()
			}
		}
	}

	context("the next episode") {
		val end = 48 * 60

		test("it is offered for as long as the settings say") {
			runTest {
				val player = Player(this).at(end - 8)
				player.state.upNext.shouldBeNull()
				player.session.timeline.upNextIn().shouldBeNull()
				player.at(end - 7).state.upNext?.title shouldBe "The Islands"
				player.session.timeline.upNextIn() shouldBe 7
				player.playback.speed = 2f
				player.at(end - 4).session.timeline.upNextIn() shouldBe 2
			}
		}

		test("credits that last until the end bring it forward") {
			runTest {
				val credits = segment(MediaSegmentType.OUTRO, 46.minutes, 48.minutes)
				val player = Player(this) { listOf(credits) }
				player.at(45 * 60).at(46 * 60 + 1).state.upNext?.number shouldBe "E10"
				player.session.timeline.upNextIn() shouldBe 119
			}
		}

		test("credits with something after them are only skipped") {
			runTest {
				val credits = segment(MediaSegmentType.OUTRO, 45.minutes, 46.minutes)
				val player = Player(this) { listOf(credits) }
				player.at(1).at(45 * 60 + 5).state.segment?.kind shouldBe SegmentKind.Credits
				player.state.upNext.shouldBeNull()
			}
		}

		test("it is not offered when that is off, after a movie or without a next one") {
			runTest {
				Player(this).apply { preferences.offersNext = false }.at(end - 1).state.upNext.shouldBeNull()
				Player(this, item(5, BaseItemKind.MOVIE)).at(end - 1).state.upNext.shouldBeNull()
				Player(this).apply { playback.next = null }.at(end - 1).state.upNext.shouldBeNull()
			}
		}

		test("accepting it finishes the episode first") {
			runTest {
				val player = Player(this).at(end - 5)
				player.actions.onPlayNext()
				player.playback.calls shouldContainExactly listOf("skip to ${end * 1_000}")
				player.host.calls.shouldBeEmpty()
				player.finish()
				player.host.calls shouldContainExactly listOf("open 0")
			}
		}

		test("when time runs out it starts at once") {
			runTest {
				val player = Player(this).at(end - 5)
				player.finish()
				player.host.calls shouldContainExactly listOf("open 0")
			}
		}

		test("turned down, it waits for somebody to ask for it") {
			runTest {
				val player = Player(this).at(end - 5)
				player.actions.onDismissUpNext()
				player.session.timeline.upNextIn().shouldBeNull()
				player.at(end - 4).session.timeline.upNextIn().shouldBeNull()
				player.finish()
				advanceTimeBy(60.minutes)
				player.host.calls.shouldBeEmpty()
				player.state.status shouldBe PlayerStatus.Ended
				player.state.upNext?.title shouldBe "The Islands"
				player.session.timeline.upNextIn().shouldBeNull()
				player.actions.onPlayNext()
				player.host.calls shouldContainExactly listOf("open 0")
			}
		}

		test("without an offer before, there is time to decide at the end") {
			runTest {
				val player = Player(this).at(60)
				player.finish()
				player.session.timeline.upNextIn() shouldBe 7
				advanceTimeBy(6_500)
				player.host.calls.shouldBeEmpty()
				player.session.timeline.upNextIn() shouldBe 1
				advanceTimeBy(1_000)
				player.host.calls shouldContainExactly listOf("open 0")

				val other = Player(this).at(60)
				other.finish()
				advanceTimeBy(2_000)
				other.actions.onDismissUpNext()
				advanceTimeBy(60_000)
				other.host.calls.shouldBeEmpty()
			}
		}

		test("it never starts by itself when the settings say so") {
			runTest {
				val player = Player(this).apply { preferences.nextTimeout = 0 }.at(end - 1)
				player.state.upNext.shouldBeNull()
				player.finish()
				advanceTimeBy(60.minutes)
				player.host.calls.shouldBeEmpty()
				player.state.upNext.shouldNotBeNull()
			}
		}

		test("the episode can be seen again") {
			runTest {
				val player = Player(this).at(60)
				player.finish()
				player.actions.onRestart()
				player.host.calls shouldContainExactly listOf("open previous")
			}
		}
	}

	context("still watching") {
		test("no answer closes the player") {
			runTest {
				val player = Player(this).at(48 * 60 - 1)
				player.finish(askToContinue = true)
				player.state.isAskingToContinue shouldBe true
				advanceTimeBy(9.seconds)
				player.host.calls.shouldBeEmpty()
				advanceTimeBy(2.seconds)
				player.host.calls shouldContainExactly listOf("leave")
			}
		}

		test("an answer goes on, and nothing closes that") {
			runTest {
				val player = Player(this).at(48 * 60 - 1)
				player.finish(askToContinue = true)
				advanceTimeBy(5.seconds)
				player.actions.onContinue()
				advanceTimeBy(60.seconds)
				player.host.calls shouldContainExactly listOf("confirm", "open 0")
			}
		}
	}

	context("settings") {
		test("tracks, speed and picture change at once") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onChoose(PlayerSetting.Subtitles, "3")
				player.choices(PlayerSetting.Subtitles).selected shouldBe "3"
				player.actions.onChoose(PlayerSetting.Subtitles, PlayerMapper.NoTrack)
				player.actions.onChoose(PlayerSetting.Audio, "2")
				player.playback.calls shouldContainExactly listOf("subtitles 3", "subtitles null", "audio 2")
				player.state.settings.first { it.setting == PlayerSetting.Audio }.value shouldBe "Dutch"
				player.actions.onChoose(PlayerSetting.Speed, "1.25")
				player.playback.speed shouldBe 1.25f
				player.actions.onChoose(PlayerSetting.Zoom, ZoomMode.STRETCH.name)
				player.playback.zoom shouldBe ZoomMode.STRETCH
			}
		}

		test("another quality opens the stream again, the same one does not") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onChoose(PlayerSetting.Quality, "100")
				player.playback.calls.shouldBeEmpty()
				player.actions.onChoose(PlayerSetting.Quality, "10")
				player.preferences.maxBitrate shouldBe "10"
				player.playback.calls shouldContainExactly listOf("reload null")
			}
		}

		test("a chapter is a place to go to") {
			runTest {
				val chapters = listOf(0, 10, 20).map { ChapterInfo(it * 600_000_000L, "Chapter at $it", imageDateModified = LocalDateTime.MIN) }
				val player = Player(this, current.copy(chapters = chapters)).at(11 * 60)
				player.actions.onOpenChoices(PlayerSetting.Chapters)
				player.choices(PlayerSetting.Chapters).selected shouldBe "600000"
				player.actions.onChoose(PlayerSetting.Chapters, "1200000")
				player.playback.calls shouldContainExactly listOf("seek 1200000")
			}
		}

		test("the statistics keep up while they are shown") {
			runTest {
				val player = Player(this).at(5)
				player.actions.onToggle(PlayerSetting.Stats, true)
				runCurrent()
				player.state.stats?.facts?.first { it.label == "Dropped frames" }?.value shouldBe "0"
				player.playback.statistics = PlaybackStatistics(droppedFrames = 12)
				advanceTimeBy(1_100)
				player.state.stats?.facts?.first { it.label == "Dropped frames" }?.value shouldBe "12"
				player.state.settings.first { it.setting == PlayerSetting.Stats }.control shouldBe SettingControl.Switch(true)
				player.actions.onToggle(PlayerSetting.Stats, false)
				player.state.stats.shouldBeNull()
			}
		}
	}

	context("subtitles from the internet") {
		val found = RemoteSubtitleInfo(id = "srt-1", name = "Drift.1080p", threeLetterIsoLanguageName = "eng", format = "srt", downloadCount = 1)

		test("they are looked for, added and shown") {
			runTest {
				val player = Player(this).at(5)
				val results = CompletableDeferred<List<RemoteSubtitleInfo>>()
				player.subtitles.onSearch = { results.await() }
				player.actions.onOpenChoices(PlayerSetting.SubtitleDownload)
				player.choices(PlayerSetting.SubtitleDownload).isLoading shouldBe true
				results.complete(listOf(found))
				runCurrent()
				val (option) = player.choices(PlayerSetting.SubtitleDownload).options
				option.id shouldBe "srt-1"
				option.detail shouldBe "English · 1 download"
				option.value shouldBe "SRT"

				player.subtitles.onAdd = { stream(MediaStreamType.SUBTITLE, "subrip", "eng", index = 7) }
				player.actions.onChoose(PlayerSetting.SubtitleDownload, "srt-1")
				runCurrent()
				player.playback.calls shouldContainExactly listOf("reload 7")
			}
		}

		test("problems are told apart") {
			runTest {
				val player = Player(this).at(5)
				fun notice() = player.choices(PlayerSetting.SubtitleDownload).notice
				player.actions.onOpenChoices(PlayerSetting.SubtitleDownload)
				runCurrent()
				notice()?.title shouldBe "No subtitles found"
				player.subtitles.onSearch = { throw offline() }
				player.actions.onOpenChoices(PlayerSetting.SubtitleDownload)
				runCurrent()
				notice()?.title shouldBe "Search failed"
				notice()?.action shouldBe "Try again"
				player.actions.onChoose(PlayerSetting.SubtitleDownload, "srt-1")
				runCurrent()
				notice()?.title shouldBe "Subtitles added"
				player.subtitles.onAdd = { throw offline() }
				player.actions.onChoose(PlayerSetting.SubtitleDownload, "srt-1")
				runCurrent()
				notice()?.title shouldBe "Not added"
				player.playback.calls.shouldBeEmpty()
			}
		}

		test("a list that is opened again meanwhile waits for what is being added") {
			runTest {
				val player = Player(this).at(5)
				player.subtitles.onSearch = { listOf(found) }
				player.actions.onOpenChoices(PlayerSetting.SubtitleDownload)
				runCurrent()
				val added = CompletableDeferred<Unit>()
				player.subtitles.onAdd = { added.await().let { stream(MediaStreamType.SUBTITLE, "subrip", "eng", index = 7) } }
				player.actions.onChoose(PlayerSetting.SubtitleDownload, "srt-1")
				player.actions.onCloseChoices(PlayerSetting.SubtitleDownload)
				runCurrent()
				player.actions.onOpenChoices(PlayerSetting.SubtitleDownload)
				runCurrent()
				player.choices(PlayerSetting.SubtitleDownload).isLoading shouldBe true
				added.complete(Unit)
				runCurrent()
				player.playback.calls shouldContainExactly listOf("reload 7")
			}
		}

		test("a problem is there when the list is opened again, but only once") {
			runTest {
				val player = Player(this).at(5)
				fun open() = player.actions.onOpenChoices(PlayerSetting.SubtitleDownload).also { runCurrent() }
				fun close() = player.actions.onCloseChoices(PlayerSetting.SubtitleDownload)
				fun add() = player.actions.onChoose(PlayerSetting.SubtitleDownload, "srt-1")
				fun title() = player.choices(PlayerSetting.SubtitleDownload).run { notice?.title ?: options.single().label }
				player.subtitles.onSearch = { listOf(found) }
				player.subtitles.onAdd = { throw offline() }
				open()
				add()
				close()
				runCurrent()
				open()
				title() shouldBe "Not added"
				close()
				open()
				title() shouldBe "Drift.1080p"

				// Try again.
				add()
				runCurrent()
				title() shouldBe "Not added"
				open()
				title() shouldBe "Drift.1080p"
			}
		}

		test("the results of one item are not offered for the next") {
			runTest {
				val player = Player(this).at(5)
				val results = CompletableDeferred<List<RemoteSubtitleInfo>>()
				player.subtitles.onSearch = { results.await() }
				player.actions.onOpenChoices(PlayerSetting.SubtitleDownload)
				player.playback.item = following
				player.at(0)
				results.complete(listOf(found))
				player.at(1).choices(PlayerSetting.SubtitleDownload).options.shouldBeEmpty()
				player.choices(PlayerSetting.SubtitleDownload).isLoading shouldBe false
			}
		}

		test("a profile that may not add any does not see them") {
			runTest {
				val player = Player(this).apply { subtitles.isAllowed = false }.at(5)
				player.state.settings.map { it.setting }.contains(PlayerSetting.SubtitleDownload) shouldBe false
				player.state.settings.first().control.shouldBeInstanceOf<SettingControl.Choices>()
			}
		}
	}
})
