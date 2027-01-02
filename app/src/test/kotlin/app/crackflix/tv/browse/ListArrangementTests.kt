package app.crackflix.tv.browse

import app.crackflix.tv.TestStrings
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.booleans.shouldBeTrue
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.ItemFilter
import org.jellyfin.sdk.model.api.ItemSortBy
import org.jellyfin.sdk.model.api.QueryFiltersLegacy
import org.jellyfin.sdk.model.api.SeriesStatus
import org.jellyfin.sdk.model.api.SortOrder
import org.jellyfin.sdk.model.api.request.GetItemsRequest

class ListArrangementTests : FunSpec({
	val options = QueryFiltersLegacy(
		genres = listOf("Crime", "Drama"),
		years = listOf(1999, 2001, 2008, 2024),
		officialRatings = listOf("PG", "R"),
	)

	test("every order falls back to the name, A first") {
		for (order in ListOrder.entries - ListOrder.Name) {
			val request = Sorting(order, isDescending = true).applyTo(GetItemsRequest())
			request.sortBy!!.last() shouldBe ItemSortBy.SORT_NAME
			request.sortOrder!!.last() shouldBe SortOrder.ASCENDING
			request.sortOrder!!.toList().dropLast(1).all { it == SortOrder.DESCENDING }.shouldBeTrue()
			request.sortOrder!!.size shouldBe request.sortBy!!.size
		}
		val byName = Sorting(ListOrder.Name, isDescending = true).applyTo(GetItemsRequest())
		byName.sortBy!!.toList() shouldContainExactly listOf(ItemSortBy.SORT_NAME)
		byName.sortOrder!!.toList() shouldContainExactly listOf(SortOrder.DESCENDING)
	}

	test("an order survives being remembered, unless the list no longer has it") {
		for (order in ListOrder.entries) for (isDescending in listOf(true, false)) {
			val sorting = Sorting(order, isDescending)
			Sorting.of(sorting.key, ListOrder.entries) shouldBe sorting
		}
		Sorting.of("-critics", ListOrder.Shows).shouldBeNull()
		Sorting.of("something", ListOrder.Movies).shouldBeNull()
	}

	test("the order is described in words") {
		Sorting(ListOrder.Name).describe(TestStrings) shouldBe "name (A–Z)"
		Sorting(ListOrder.Added).describe(TestStrings) shouldBe "date added (newest first)"
		Sorting(ListOrder.Length, isDescending = true).describe(TestStrings) shouldBe "length (longest first)"
	}

	test("filters become what the server understands") {
		val filters = ListFilters(TestStrings, BaseItemKind.MOVIE)
		var control = filters.control(options)
		control = control.toggle(ListFilters.Unwatched).toggle(ListFilters.Favorites)
		control = control.with(control.groups.first { it.id == ListFilters.Genre }.choose("Drama"))
		control = control.with(control.groups.first { it.id == ListFilters.Decade }.choose("2000"))
		control = control.with(control.groups.first { it.id == ListFilters.Resolution }.choose(ListFilters.UltraHd))
		control.activeCount shouldBe 5

		val request = filters.apply(control, GetItemsRequest(filters = listOf(ItemFilter.IS_NOT_FOLDER)))
		request.filters!!.toList() shouldContainExactly listOf(ItemFilter.IS_NOT_FOLDER, ItemFilter.IS_UNPLAYED)
		request.isFavorite shouldBe true
		request.genres!!.toList() shouldContainExactly listOf("Drama")
		request.years!!.toList() shouldContainExactly (2000..2009).toList()
		request.is4k shouldBe true
		request.isHd.shouldBeNull()
	}

	test("without a choice a filter leaves the list alone") {
		val filters = ListFilters(TestStrings, BaseItemKind.SERIES)
		val all = GetItemsRequest(isFavorite = true)
		filters.apply(filters.control(options), all) shouldBe all
	}

	test("the resolution is one of three") {
		val filters = ListFilters(TestStrings, BaseItemKind.MOVIE)
		fun requestFor(resolution: String) = filters.control().let { control ->
			filters.apply(control.with(control.groups.first { it.id == ListFilters.Resolution }.choose(resolution)), GetItemsRequest())
		}
		requestFor(ListFilters.Hd).isHd shouldBe true
		requestFor(ListFilters.Sd).isHd shouldBe false
		requestFor(ListFilters.Sd).is4k.shouldBeNull()
	}

	test("a list offers only filters that can apply to it") {
		fun ids(filters: ListFilters) = filters.control(options).let { control -> control.toggles.map { it.id } + control.groups.map { it.id } }
		ids(ListFilters(TestStrings, BaseItemKind.SERIES)) shouldContainExactly
			listOf(ListFilters.Unwatched, ListFilters.Favorites, ListFilters.Genre, ListFilters.Decade, ListFilters.AgeRating, ListFilters.Status)
		ids(ListFilters(TestStrings, BaseItemKind.MOVIE, withGenres = false, withFavorites = false)) shouldContainExactly
			listOf(ListFilters.Unwatched, ListFilters.InProgress, ListFilters.Decade, ListFilters.AgeRating, ListFilters.Resolution)
	}

	test("choices arrive later without losing what was picked") {
		val filters = ListFilters(TestStrings, BaseItemKind.SERIES)
		var control = filters.control()
		control.groups.first { it.id == ListFilters.Genre }.choices.shouldBeEmpty()
		control = control.toggle(ListFilters.Unwatched)
		control = control.with(control.groups.first { it.id == ListFilters.Status }.choose(SeriesStatus.ENDED.serialName))

		control = filters.control(options, control)
		control.activeCount shouldBe 2
		control.groups.first { it.id == ListFilters.Genre }.choices.map { it.label } shouldContainExactly listOf("Crime", "Drama")
		control.groups.first { it.id == ListFilters.Decade }.choices.map { it.label } shouldContainExactly listOf("2020s", "2000s", "1990s")
		filters.apply(control, GetItemsRequest()).seriesStatus!!.toList() shouldContainExactly listOf(SeriesStatus.ENDED)
	}
})
