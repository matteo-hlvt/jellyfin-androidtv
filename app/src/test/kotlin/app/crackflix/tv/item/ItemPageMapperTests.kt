package app.crackflix.tv.item

import app.crackflix.tv.TestClock
import app.crackflix.tv.TestStrings
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.offline
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.detail.DetailProblem
import app.crackflix.tv.ui.detail.DetailSheet
import app.crackflix.tv.ui.detail.PersonFact
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.userData
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PersonKind
import org.jellyfin.sdk.model.api.VideoRangeType
import java.time.LocalDateTime
import java.util.Locale

@OptIn(ExperimentalCoroutinesApi::class)
class ItemPageMapperTests : FunSpec({
	val locale = Locale.getDefault()
	beforeTest {
		Dispatchers.setMain(StandardTestDispatcher())
		Locale.setDefault(Locale.UK)
	}
	afterTest {
		Dispatchers.resetMain()
		Locale.setDefault(locale)
	}

	fun person(number: Int, name: String, kind: PersonKind, role: String? = null) =
		BaseItemPerson(id = id(number), name = name, role = role, type = kind)

	test("the panel says what the file is and what is in it") {
		runTest {
			val page = TestItemPage(Route.Item(id(10), BaseItemKind.MOVIE))
			page.library.onItem = {
				movie(10).copy(
					dateCreated = LocalDateTime.of(2026, 5, 20, 12, 0),
					mediaSources = listOf(
						source(
							10,
							name = "Glasshouse.2025.2160p.UHD.BluRay.REMUX.HEVC-GRP",
							width = 3840,
							height = 2160,
							size = 48_200_000_000,
							range = VideoRangeType.HDR10,
							streams = listOf(
								stream(MediaStreamType.AUDIO, "truehd", "eng", channels = 8, index = 1),
								stream(MediaStreamType.AUDIO, "ac3", "fre", channels = 6, index = 2),
								stream(MediaStreamType.SUBTITLE, "subrip", "dut", index = 3),
							),
						),
					),
				)
			}
			page.show()
			advanceUntilIdle()
			page.movie.version!!.run {
				name shouldBe "4K Remux"
				format shouldBe "HEVC 10-BIT · HDR10 · 48.2 GB"
				facts.map { "${it.label}: ${it.value}" } shouldContainExactly
					listOf("Audio: TrueHD · 7.1 +1", "Subtitles: Dutch", "Bitrate: 24 Mbps", "Library: Movies", "Added: 3 days ago")
				others.shouldBeNull()
			}
		}
	}

	test("versions that would look the same go by their file name") {
		val sources = listOf(source(10, "Glasshouse (2025) - Theatrical"), source(11, "Glasshouse (2025) - Extended"), source(12, "Fan edit"))
		val text = ItemText(TestStrings, MediaText(TestStrings, TestClock()), TestClock())
		val sheet = VersionMapper(TestStrings, text).sheet(ItemDetails(item = movie(10).copy(mediaSources = sources)))!!
		sheet.versions.map { it.label } shouldContainExactly listOf("Glasshouse (2025) - Theatrical", "Glasshouse (2025) - Extended", "Fan edit")
		sheet.versions.first().value shouldBe "9.4 GB"
	}

	test("everybody is in the cast once, with everything they did") {
		runTest {
			val page = TestItemPage(Route.Item(id(10), BaseItemKind.MOVIE))
			page.library.onItem = {
				movie(10).copy(
					people = listOf(
						person(1, "Iris", PersonKind.ACTOR, "Ada"),
						person(2, "Tomas", PersonKind.DIRECTOR),
						person(1, "Iris", PersonKind.WRITER, ""),
					),
				)
			}
			page.show()
			advanceUntilIdle()
			val row = page.movie.rows.first()
			row.detail shouldBe "2 people"
			row.cards.map { "${it.title}: ${it.meta}" } shouldContainExactly listOf("Iris: Ada, Writer", "Tomas: Director")
			page.viewModel.onCard(row, row.cards[1])
			advanceUntilIdle()
			page.events shouldContainExactly listOf(ItemEvent.OpenPage(Route.Item(id(2), BaseItemKind.PERSON)))
		}
	}

	test("an episode shows its guests apart, and the episodes after it before those it follows") {
		runTest {
			val episodes = (1..4).map { episode(100 + it, series = 1, season = 4, episode = it).copy(seasonId = id(44), seasonName = "Season 4") }
			val page = TestItemPage(Route.Item(id(102), BaseItemKind.EPISODE))
			page.library.onItem = { item ->
				if (item == id(1)) {
					item(1, BaseItemKind.SERIES, "Series 1").copy(people = listOf(person(1, "Iris", PersonKind.ACTOR, "Ada")), officialRating = "TV-MA")
				} else {
					episodes[1].copy(
						people = listOf(person(2, "Mina", PersonKind.GUEST_STAR, "Sam")),
						premiereDate = LocalDateTime.of(2026, 5, 23, 12, 0),
						runTimeTicks = 51 * TicksPerMinute,
						mediaSources = listOf(source(102)),
						userData = userData(played = true),
					)
				}
			}
			page.repository.onEpisodes = { episodes }
			page.repository.onNeighbours = { episodes.take(3) }
			page.show()
			advanceUntilIdle()
			page.episode.run {
				breadcrumb shouldContainExactly listOf("TV shows", "Series 1", "Season 4", "Episode 2")
				info.facts shouldContainExactly listOf("S04 E02", "23 May 2026", "51m", "Ends at 20:41")
				actions.labels.take(2) shouldContainExactly listOf("Play episode", "Watched")
				actions.last().icon shouldBe CrackflixIcons.EllipsisVertical
				rows.map { row -> row.title to row.cards.map { it.title } } shouldContainExactly listOf(
					"Cast & crew" to listOf("Iris"),
					"Guest stars" to listOf("Mina"),
					"More from Season 4" to listOf("Episode 3", "Episode 4", "Episode 1"),
				)
				sheets.menu() shouldContainExactly listOf(ItemAction.NextEpisode, ItemAction.PreviousEpisode, ItemAction.Series, ItemAction.Season)
			}
			page.viewModel.onAction(ItemAction.NextEpisode)
			page.viewModel.onAction(ItemAction.Season)
			advanceUntilIdle()
			page.events shouldContainExactly
				listOf(ItemEvent.OpenItem(episodes[2]), ItemEvent.OpenPage(Route.Item(id(1), BaseItemKind.SERIES, season = id(44))))
		}
	}

	context("people") {
		val iris = item(7, BaseItemKind.PERSON, "Iris Halloran", userData = userData()).copy(
			premiereDate = LocalDateTime.of(1974, 1, 29, 12, 0),
			productionLocations = listOf("Bergen, Norway"),
			providerIds = mapOf("Tmdb" to "4242"),
		)

		fun page(deployment: Deployment, person: BaseItemDto = iris) = TestItemPage(Route.Item(id(7), BaseItemKind.PERSON), deployment).apply {
			library.onItem = { person }
			library.onItems = { request ->
				when {
					request.includeItemTypes?.size == 2 ->
						listOf(movie(10, "Northbound"), movie(11, "Undertow"), movie(12)).map {
							it.copy(people = listOf(person(7, "Iris Halloran", PersonKind.ACTOR), person(8, "Else", PersonKind.DIRECTOR)))
						}
					request.includeItemTypes?.single() == BaseItemKind.MOVIE -> listOf(movie(10, "Northbound"), movie(11, "Undertow"), movie(12))
					else -> emptyList()
				}
			}
		}

		test("a person has facts, what is here of them, and a way to the rest") {
			runTest {
				val page = page(Deployment(seerrUrl = "https://requests.example.org")).show()
				advanceUntilIdle()
				page.person.run {
					summary shouldContainExactly listOf("Actor", "3 credits in this library")
					facts shouldContainExactly listOf(
						PersonFact("Born", "29 Jan 1974", "52"),
						PersonFact("Birthplace", "Bergen, Norway"),
						PersonFact("Department", "Acting"),
						PersonFact("Known for", "Northbound · Undertow"),
					)
					rows.filter { it.cards.isNotEmpty() }.map { it.title to it.detail } shouldContainExactly listOf("Movies" to "3 in library")
				}
				page.viewModel.onAction(ItemAction.Tmdb)
				advanceUntilIdle()
				page.events shouldContainExactly listOf(ItemEvent.OpenPage(Route.SeerrPerson(4242)))
			}
		}

		test("without a request server there is no way to it, and somebody who died has an age no more") {
			runTest {
				val page = page(Deployment(), iris.copy(endDate = LocalDateTime.of(2020, 1, 2, 12, 0))).show()
				advanceUntilIdle()
				page.person.actions.labels shouldContainExactly listOf("Favorite")
				page.person.facts.take(2) shouldContainExactly listOf(PersonFact("Born", "29 Jan 1974"), PersonFact("Died", "2 Jan 2020", "45"))
			}
		}

		test("titles that could not be loaded are not passed off as none") {
			runTest {
				val page = page(Deployment())
				page.library.onItems = { throw offline() }
				page.show()
				advanceUntilIdle()
				page.page.shouldBeInstanceOf<ItemPage.Problem>().problem shouldBe DetailProblem.Offline
			}
		}
	}

	test("a collection keeps movies and shows apart and only deletes itself") {
		runTest {
			val page = TestItemPage(Route.Item(id(5), BaseItemKind.BOX_SET))
			page.library.onItem = { item(5, BaseItemKind.BOX_SET, "The Salt Road", userData = userData()).copy(canDelete = true) }
			page.library.onItems = {
				listOf(
					movie(10).copy(productionYear = 2015, userData = userData(played = true)),
					movie(11).copy(productionYear = 2021),
					item(1, BaseItemKind.SERIES, "Nightjar"),
					item(2, BaseItemKind.SERIES, "Static"),
				)
			}
			page.show()
			advanceUntilIdle()
			page.collection.run {
				info.facts shouldContainExactly listOf("2 movies · 2 shows", "2015–2021")
				facts.map { "${it.label}: ${it.value}" } shouldContainExactly listOf("Movies: 2", "TV shows: 2")
				watched shouldBe .25f
				rows.map { it.cards.size } shouldContainExactly listOf(2, 2, 0)
				actions.labels.take(2) shouldContainExactly listOf("Play all", "Shuffle")
				sheets.getValue(ItemAction.Delete).shouldBeInstanceOf<DetailSheet.Confirm>().message shouldBe
					"This removes the collection for everyone. The titles in it stay, unless their files are in the folder of the collection itself."
			}
		}
	}
})
