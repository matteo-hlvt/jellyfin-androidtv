package app.crackflix.tv.requests.section

import app.crackflix.tv.TestStrings
import app.crackflix.tv.requests.RequestFixture
import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.SeerrFailure
import app.crackflix.tv.seerr.SeerrResult
import app.crackflix.tv.seerr.UnreachableReason
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.ui.browse.BrowseContent
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class DiscoverRowsTests : FunSpec({
	test("after a failure of everything, rows still appear from the top down") {
		runTest {
			RequestFixture(this).use { tv ->
				tv.link()
				val mapper = RequestMapper(MediaText(TestStrings))
				val noNetwork = SeerrFailure.Access(AccessProblem.Unreachable(UnreachableReason.CONNECTION))
				var isOffline = true
				var trending = CompletableDeferred(Unit)
				fun row(id: String, wait: suspend () -> Unit = {}) = DiscoverRow(id, id) { page ->
					wait()
					if (isOffline) SeerrResult.Failure(noNetwork) else tv.client.catalog.trending(page = page)
				}
				val rows = DiscoverRows(
					backgroundScope,
					listOf(row("trending") { trending.await() }, row("movies"), row("shows")),
					PillDetails(tv.client.catalog, mapper),
					mapper,
				)
				rows.load()
				rows.content.value.listing.content shouldBe BrowseContent.Offline

				isOffline = false
				trending = CompletableDeferred()
				launch { rows.load() }
				advanceUntilIdle()
				(rows.content.value.listing.content as BrowseContent.Rows).rows.map { it.id to it.isLoading } shouldContainExactly
					listOf("trending" to true, "movies" to true, "shows" to true)
				trending.complete(Unit)
				advanceUntilIdle()
				(rows.content.value.listing.content as BrowseContent.Rows).rows.map { it.id to it.isLoading } shouldContainExactly
					listOf("trending" to false, "movies" to false, "shows" to false)
			}
		}
	}
})
