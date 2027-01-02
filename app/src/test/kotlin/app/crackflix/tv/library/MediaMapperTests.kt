package app.crackflix.tv.library

import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.testApi
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.ThumbShape
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ImageType
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class MediaMapperTests : FunSpec({
	val clock = TestClock()
	val mapper = MediaMapper(ItemArt(testApi()), MediaText(TestStrings, clock), TestStrings, clock)

	/** Midnight in UTC, the way the SDK hands it over. */
	fun premiere(day: String): LocalDateTime =
		LocalDate.parse(day).atStartOfDay(ZoneOffset.UTC).withZoneSameInstant(ZoneId.systemDefault()).toLocalDateTime()

	test("a movie shows its year and nothing about types unless asked") {
		val movie = item(1, BaseItemKind.MOVIE, "Glasshouse")
			.copy(productionYear = 2024, runTimeTicks = 118 * TicksPerMinute, officialRating = "R")
		with(mapper.poster(movie)) {
			title shouldBe "Glasshouse"
			meta shouldBe "2024"
			type.shouldBeNull()
			progress.shouldBeNull()
			reflection!!.facts shouldContainExactly listOf("2024", "R", "1h 58m")
		}
		mapper.poster(movie, withType = true).type shouldBe MediaType.Movie
	}

	test("the pill shows the picture of the card it is about") {
		val movie = item(1, BaseItemKind.MOVIE, "Glasshouse")
			.copy(imageTags = mapOf(ImageType.PRIMARY to "poster", ImageType.THUMB to "wide"))
		listOf(mapper.landscape(movie) to ThumbShape.Landscape, mapper.poster(movie) to ThumbShape.Poster).forEach { (card, shape) ->
			card.reflection!!.art shouldBe card.art
			card.reflection!!.artShape shouldBe shape
		}
	}

	test("an episode is shown as part of its series") {
		val item = episode(2, series = 9, season = 4, episode = 9, name = "Low Tide", userData = userData(position = 30 * TicksPerMinute))
			.copy(runTimeTicks = 48 * TicksPerMinute)
		with(mapper.landscape(item)) {
			title shouldBe "Series 9"
			meta shouldBe "S04 E09 · 18m left"
			progress shouldBe 0.625f
			playable shouldBe true
			reflection!!.artShape shouldBe ThumbShape.Landscape
			reflection!!.facts shouldContainExactly listOf("S04 E09", "48m", "18m left", "Ends at 20:08")
			reflection!!.chips shouldContainExactly listOf(MetaChip.state("RESUME"))
		}
	}

	test("a program says on which channel it is and until when") {
		val news = item(9, BaseItemKind.PROGRAM, "News").copy(
			channelName = "Channel 4",
			runTimeTicks = 30 * TicksPerMinute,
			endDate = LocalDateTime.ofInstant(Instant.parse("2026-05-23T20:15:00Z"), ZoneId.systemDefault()),
		)
		mapper.landscape(news).meta shouldBe "Channel 4 · Ends at 20:15"
		mapper.landscape(news.copy(endDate = null)).meta shouldBe "Channel 4"
	}

	test("the years of a series tell whether it goes on") {
		val series = item(3, BaseItemKind.SERIES).copy(productionYear = 2019, childCount = 4)
		mapper.pill(series.copy(status = "Continuing")).facts shouldContainExactly listOf("2019–", "4 seasons")
		mapper.pill(series.copy(status = "Ended", endDate = LocalDateTime.of(2023, 5, 1, 12, 0))).facts shouldContainExactly
			listOf("2019–2023", "4 seasons")
		mapper.pill(series.copy(status = "Ended")).facts shouldContainExactly listOf("2019", "4 seasons")
	}

	test("nothing is made up about an item the server knows little about") {
		val movie = item(4, BaseItemKind.MOVIE, "Home video")
		with(mapper.hero(movie)) {
			facts.shouldBeEmpty()
			chips.shouldBeEmpty()
			overview.shouldBeNull()
			badge.shouldBeNull()
			backdrop.shouldBeNull()
		}
		mapper.landscape(movie).meta.shouldBeNull()
	}

	test("scores of zero are missing scores") {
		mapper.scores(item(5, BaseItemKind.MOVIE).copy(communityRating = 0f, criticRating = 0f)).shouldBeEmpty()
		mapper.scores(item(5, BaseItemKind.MOVIE).copy(communityRating = 8.3f, criticRating = 94f)) shouldContainExactly
			listOf(MetaChip.Stars("8.3"), MetaChip.Critics("94%"))
	}

	test("the hero of an episode talks about the series") {
		val item = episode(6, series = 9, season = 1, episode = 2).copy(overview = "What happens in it")
		val series = item(9, BaseItemKind.SERIES, "Series 9").copy(
			productionYear = 2021,
			childCount = 2,
			overview = "What it is about",
			genres = listOf("Drama", "Crime", "Mystery"),
		)
		mapper.hero(item).overview.shouldBeNull()
		with(mapper.hero(item, series)) {
			id shouldBe item.id.toString()
			title shouldBe "Series 9"
			overview shouldBe "What it is about"
			facts shouldContainExactly listOf("2021", "2 seasons", "Drama · Crime")
		}
	}

	test("new episodes and seasons are marked for a while") {
		val item = episode(7, series = 9, season = 2, episode = 1)
		fun badge(day: String, season: Int = 2, episode: Int = 1) =
			mapper.hero(item.copy(premiereDate = premiere(day), parentIndexNumber = season, indexNumber = episode)).badge

		badge("2026-05-23") shouldBe "New season"
		badge("2026-04-25") shouldBe "New season"
		badge("2026-04-01").shouldBeNull()
		badge("2026-05-20", season = 1) shouldBe "New episode"
		badge("2026-05-20", episode = 4) shouldBe "New episode"
		badge("2026-05-10", episode = 4).shouldBeNull()
		badge("2026-05-24").shouldBeNull()
	}

	test("artwork comes from the closest item that has some") {
		val series = id(9)
		val item = episode(8, series = 9, season = 1, episode = 1)
			.copy(seriesPrimaryImageTag = "poster", parentLogoItemId = series, parentLogoImageTag = "logo")
		mapper.poster(item).art.url.shouldNotBeNull().let {
			it shouldStartWith "https://jellyfin.test/Items/$series/Images/Primary"
			it shouldContain "tag=poster"
		}
		mapper.hero(item).logo?.url.shouldNotBeNull() shouldContain "/Items/$series/Images/Logo"
		mapper.landscape(item).art.url.shouldBeNull()
		mapper.landscape(item.copy(imageTags = mapOf(ImageType.PRIMARY to "still"))).art.url.shouldNotBeNull() shouldContain
			"/Items/${item.id}/Images/Primary"
	}

	test("everything of a series has the same fallback colour") {
		val item = episode(8, series = 9, season = 1, episode = 1)
		mapper.landscape(item).art.hue shouldBe mapper.poster(item(9, BaseItemKind.SERIES, "Series 9")).art.hue
	}
})
