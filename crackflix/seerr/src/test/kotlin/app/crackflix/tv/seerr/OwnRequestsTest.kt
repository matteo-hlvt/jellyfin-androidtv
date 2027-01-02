package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList

private fun <T> SeerrResult<T>.value(): T = shouldBeInstanceOf<SeerrResult.Success<T>>().value

class OwnRequestsTest : FunSpec({
	test("the list holds the account's requests only, even for an administrator") {
		tvTest {
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_ADMIN))
			linked()
			val own = seerr.addRequest(MAYA.id, "movie", 501)
			seerr.addRequest(JONAS.id, "movie", 502)
			client.requests.mine().value().items.map { it.id } shouldBe listOf(own)
			seerr.calls.last().query["requestedBy"] shouldBe MAYA.id.toString()
		}
	}

	test("requests of others are dropped even if Seerr lists them") {
		tvTest {
			linked()
			val own = seerr.addRequest(MAYA.id, "movie", 501)
			seerr.addRequest(JONAS.id, "movie", 502)
			seerr.ignoreOwnerFilter = true
			client.requests.mine().value().items.map { it.id } shouldBe listOf(own)
			events shouldContain SeerrEvent.ForeignRequestsDropped(1)
		}
	}

	test("filters and pages") {
		tvTest {
			linked()
			val pending = seerr.addRequest(MAYA.id, "movie", 501)
			val approved = seerr.addRequest(MAYA.id, "movie", 502).also(seerr::approve)
			val declined = seerr.addRequest(MAYA.id, "tv", 602, listOf(1)).also(seerr::decline)
			val failed = seerr.addRequest(MAYA.id, "movie", 503).also(seerr::fail)
			val requests = client.requests
			requests.mine(RequestFilter.PENDING).value().items.map { it.id } shouldBe listOf(pending)
			requests.mine(RequestFilter.APPROVED).value().items.map { it.id } shouldBe listOf(approved)
			requests.mine().value().items.associate { it.id to it.displayStatus } shouldBe mapOf(
				failed to DisplayStatus.FAILED,
				declined to DisplayStatus.DECLINED,
				approved to DisplayStatus.APPROVED,
				pending to DisplayStatus.REQUESTED,
			)
			repeat(20) { seerr.addRequest(MAYA.id, "movie", 504) }
			requests.mine().value().run { Triple(items.size, totalPages, hasNext) } shouldBe Triple(20, 2, true)
			requests.mine(page = 2).value().run { Triple(items.size, page, hasNext) } shouldBe Triple(4, 2, false)
		}
	}

	test("a request for a season goes by that season, whatever is there of the series or on its way") {
		tvTest {
			linked()
			val first = seerr.addRequest(MAYA.id, "tv", 501, listOf(1)).also(seerr::complete)
			val second = seerr.addRequest(MAYA.id, "tv", 501, listOf(2)).also(seerr::approve)
			seerr.addRequest(JONAS.id, "tv", 501, listOf(3)).also { seerr.download(it, .5) }
			val expected = mapOf(second to DisplayStatus.APPROVED, first to DisplayStatus.AVAILABLE)
			client.requests.mine().value().items.associate { it.id to it.displayStatus } shouldBe expected
			client.catalog.series(501).value().library.ownRequests.associate { it.id to it.displayStatus } shouldBe expected
		}
	}

	test("titles are filled in one after the other and kept") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			seerr.addRequest(MAYA.id, "tv", 501, listOf(1))
			val steps = client.requests.mineWithTitles().toList().map { step -> step.value().items.map { it.summary?.title } }
			steps shouldBe listOf(listOf(null, null), listOf("Northwind County", null), listOf("Northwind County", "Salt & Iron"))
			val calls = seerr.calls.size
			client.requests.mineWithTitles().toList().single().value().items.map { it.summary?.year } shouldBe listOf(2021, 2024)
			seerr.calls.size shouldBe calls + 1
		}
	}

	test("the titles of a page that is there already do not need the list again") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			val page = client.requests.mineWithTitles().first().value()
			client.requests.withTitles(page).toList().last().value().items.map { it.summary?.title } shouldBe listOf("Salt & Iron")
			seerr.calls.count { it.path == "request" } shouldBe 1
		}
	}

	test("a title nobody knows does not hold up the others") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			seerr.addRequest(MAYA.id, "movie", 999)
			client.requests.mineWithTitles().toList().last().value().items.map { it.summary?.title } shouldBe listOf(null, "Salt & Iron")
		}
	}

	test("a switch while titles are filled in ends the list") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			seerr.beforeCall = { if (it.path == "movie/501") profiles.value = jonas }
			client.requests.mineWithTitles().toList().last() shouldBe SeerrResult.Failure(SeerrFailure.ProfileChanged)

			linked()
			client.requests.mineWithTitles().toList().single().value().items shouldBe emptyList()
		}
	}

	test("a list never goes on with the session of the next profile") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			profiles.value = jonas
			linked()
			profiles.value = maya
			client.connect()
			val steps = mutableListOf<SeerrResult<*>>()
			client.requests.mineWithTitles().collect { step ->
				steps += step
				if (steps.size == 1) {
					profiles.value = jonas
					client.connect().shouldBeInstanceOf<SeerrState.Linked>()
				}
			}
			steps.last() shouldBe SeerrResult.Failure(SeerrFailure.ProfileChanged)
			seerr.calls.none { it.path == "movie/501" } shouldBe true
		}
	}

	test("titles known to one profile are looked up again for the next") {
		tvTest {
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			seerr.addRequest(JONAS.id, "movie", 501)
			client.requests.mineWithTitles().collect()
			profiles.value = jonas
			linked()
			client.requests.mineWithTitles().toList().size shouldBe 2
			seerr.calls.last().run { path to accountId } shouldBe ("movie/501" to JONAS.id)
		}
	}

	test("the quota is the one of the verified account") {
		tvTest {
			seerr.setAccount(MAYA.copy(movieLimit = 5))
			linked()
			seerr.addRequest(MAYA.id, "movie", 501)
			client.requests.quotas().value().movies shouldBe Quota(limit = 5, days = 7, used = 1, remaining = 4, restricted = false)
			seerr.calls.last().path shouldBe "user/${MAYA.id}/quota"
		}
	}

	test("servers and folders are read with the advanced permission only") {
		tvTest {
			linked()
			val calls = seerr.calls.size
			client.requests.services(MediaType.MOVIE) shouldBe SeerrResult.Failure(SeerrFailure.PermissionDenied)
			seerr.calls.size shouldBe calls
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_ADVANCED))
			client.connect()
			val service = client.requests.services(MediaType.SERIES).value().single()
			client.requests.serviceDetails(MediaType.SERIES, service.id).value().run {
				profiles.map { it.name } shouldBe listOf("HD-1080p", "HD-720p")
				defaultProfileId shouldBe 4
				rootFolders.single().freeBytes shouldBe 2_400_000_000_000L
			}
			seerr.calls.last().path shouldBe "service/sonarr/0"
		}
	}

	test("an answer that is no list is an error, not an empty list") {
		tvTest {
			linked()
			seerr.failNext("request", Fault.Answer(200, """{"ok":true}"""))
			client.requests.mine() shouldBe SeerrResult.Failure(SeerrFailure.UnexpectedAnswer)
		}
	}
})
