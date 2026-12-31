package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.fake.FakeAccount
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.JONAS
import app.crackflix.tv.seerr.fake.FakeSeerr.Companion.MAYA
import app.crackflix.tv.seerr.fake.Fault
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceUntilIdle

private fun refused(reason: RequestRefusal) = SubmitResult.Refused(reason)

class WriteTest : FunSpec({
	test("each request belongs to the profile that confirmed it") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			confirmation.profileName shouldBe "Maya"
			confirmation.accountName shouldBe "Maya"
			confirmation.autoApproved shouldBe false
			val created = client.requests.submit(confirmation).shouldBeInstanceOf<SubmitResult.Created>().request
			created.status shouldBe RequestStatus.PENDING
			created.displayStatus shouldBe DisplayStatus.REQUESTED
			created.title shouldBe saltAndIron.key

			profiles.value = jonas
			linked()
			submit(northwind(1, 2)).shouldBeInstanceOf<SubmitResult.Created>().request.seasons.map { it.number } shouldBe listOf(1, 2)
			profiles.value = maya
			client.connect()
			submit(nightjar).shouldBeInstanceOf<SubmitResult.Created>()
			posts().map { it.accountId } shouldBe listOf(MAYA.id, JONAS.id, MAYA.id)
		}
	}

	test("the body says what is wanted and nothing about who wants it") {
		tvTest {
			linked()
			submit(northwind(2, 1))
			submit(saltAndIron)
			posts().map { it.body } shouldBe listOf(
				"""{"mediaType":"tv","mediaId":501,"is4k":false,"seasons":[1,2]}""",
				"""{"mediaType":"movie","mediaId":501,"is4k":false}""",
			)
		}
	}

	test("a series needs explicit seasons") {
		shouldThrow<IllegalArgumentException> { RequestDraft.series(501, emptySet()) }
		shouldThrow<IllegalArgumentException> { RequestDraft.series(501, setOf(-1)) }
	}

	test("server, profile and folder are sent only with the permission for them") {
		tvTest {
			linked()
			val draft = RequestDraft.movie(501, service = ServiceChoice(serverId = 0, profileId = 6, rootFolder = "/media/movies"))
			client.requests.prepare(draft) shouldBe PrepareResult.Refused(RequestRefusal.NotPermitted)
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_ADVANCED))
			client.connect()
			submit(draft).shouldBeInstanceOf<SubmitResult.Created>().request.profileId shouldBe 6
			posts().single().body shouldBe
				"""{"mediaType":"movie","mediaId":501,"is4k":false,"serverId":0,"profileId":6,"rootFolder":"/media/movies"}"""
		}
	}

	test("a confirmation is good for one press") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			client.requests.submit(confirmation)
			client.requests.submit(confirmation) shouldBe refused(RequestRefusal.ConfirmationUsed)
			posts().size shouldBe 1
		}
	}

	test("double presses write once, with one confirmation or with two") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			val other = prepare(saltAndIron)
			val results = listOf(confirmation, confirmation, other).map { scope.async { client.requests.submit(it) } }.awaitAll()
			results[0].shouldBeInstanceOf<SubmitResult.Created>()
			results.drop(1) shouldBe listOf(refused(RequestRefusal.ConfirmationUsed), refused(RequestRefusal.AlreadyRunning))
			posts().size shouldBe 1
		}
	}

	test("a confirmation is void after a switch, even back to the same person") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			profiles.value = jonas
			linked()
			val calls = seerr.calls.size
			client.requests.submit(confirmation) shouldBe refused(RequestRefusal.ConfirmationVoid)
			seerr.calls.size shouldBe calls

			profiles.value = maya
			client.connect()
			val second = prepare(saltAndIron)
			profiles.value = jonas
			profiles.value = maya
			client.connect()
			client.requests.submit(second) shouldBe refused(RequestRefusal.ConfirmationVoid)
			posts().shouldBeEmpty()
		}
	}

	test("a confirmation is void when the profile is linked to a new Seerr account") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			seerr.expireSessions()
			client.catalog.trending()
			seerr.setAccount(MAYA.copy(jellyfinUserId = null))
			linked()
			client.requests.submit(confirmation) shouldBe refused(RequestRefusal.ConfirmationVoid)
			posts().shouldBeEmpty()
		}
	}

	test("a confirmation does not outlive the session it was given for") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			seerr.expireSessions()
			client.catalog.trending()
			linked()
			client.requests.submit(confirmation) shouldBe refused(RequestRefusal.ConfirmationVoid)
			posts().shouldBeEmpty()

			// A gate that closes for a while does not end the session.
			val second = prepare(saltAndIron)
			seerr.gateCookie = "open-sesame"
			client.catalog.trending()
			seerr.gateCookie = null
			client.connect()
			client.requests.submit(second).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	for (path in listOf("settings/", "user/", "auth/me")) for (late in listOf(false, true)) {
		test("a switch during the check $path (${if (late) "after" else "before"} Seerr acted) prevents the write") {
			tvTest {
				linked()
				val confirmation = prepare(saltAndIron)
				val switch = { seen: String -> if (seen.startsWith(path)) profiles.value = jonas }
				if (late) seerr.beforeAnswer = { switch(it.path) } else seerr.beforeCall = { switch(it.path) }
				client.requests.submit(confirmation) shouldBe refused(RequestRefusal.ConfirmationVoid)
				posts().shouldBeEmpty()
			}
		}
	}

	test("a switch during the write itself is reported, and nothing is repeated for either profile") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			seerr.beforeAnswer = { if (it.method == "POST") profiles.value = jonas }
			client.requests.submit(confirmation) shouldBe SubmitResult.ProfileChangedWhileSending
			seerr.beforeAnswer = {}
			linked()
			posts().map { it.accountId } shouldBe listOf(MAYA.id)

			// Back again, the question is still open and is answered by looking, not by sending.
			profiles.value = maya
			client.connect()
			val open = client.requests.prepare(saltAndIron).shouldBeInstanceOf<PrepareResult.Refused>().reason
				.shouldBeInstanceOf<RequestRefusal.Unresolved>().request
			client.requests.refresh(open).shouldBeInstanceOf<RefreshResult.Exists>()
			posts().size shouldBe 1
		}
	}

	test("nothing is written when the session answers for somebody else or for nobody") {
		val changes = listOf<TestTv.() -> Unit>(
			{ seerr.setAccount(MAYA.copy(jellyfinUserId = JONAS.jellyfinUserId)) },
			{ seerr.setAccount(MAYA.copy(jellyfinUserId = null)) },
			{ seerr.hideJellyfinId = true },
		)
		for (change in changes) tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			change()
			client.requests.submit(confirmation) shouldBe refused(SeerrFailure.IdentityMismatch)
			posts().shouldBeEmpty()
			state.shouldBeInstanceOf<SeerrState.NotLinked>().reason shouldBe UnlinkedReason.IDENTITY_MISMATCH
			store.entries.keys.shouldBeEmpty()
		}
	}

	test("nothing is written with an expired session, behind a closed gate or offline") {
		tvTest {
			linked()
			var confirmation = prepare(saltAndIron)
			seerr.failNext("auth/me", Fault.NoConnection)
			client.requests.submit(confirmation) shouldBe
				refused(SeerrFailure.Access(AccessProblem.Unreachable(UnreachableReason.CONNECTION)))

			confirmation = prepare(saltAndIron)
			seerr.gateCookie = "open-sesame"
			client.requests.submit(confirmation) shouldBe refused(SeerrFailure.Access(AccessProblem.GateBlocked(GateAnswer.UNAUTHORIZED)))
			seerr.gateCookie = null
			client.connect()

			confirmation = prepare(saltAndIron)
			seerr.expireSessions()
			client.requests.submit(confirmation) shouldBe refused(SeerrFailure.SessionExpired)
			posts().shouldBeEmpty()
		}
	}

	test("permission is checked again right before the write") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			seerr.setAccount(MAYA.copy(permissions = 0))
			client.requests.submit(confirmation) shouldBe refused(RequestRefusal.NotPermitted)
			client.requests.prepare(saltAndIron) shouldBe PrepareResult.Refused(RequestRefusal.NotPermitted)
			posts().shouldBeEmpty()
		}
	}

	test("4K needs both the setting and the permission") {
		tvTest {
			linked()
			val draft = RequestDraft.movie(501, is4k = true)
			client.requests.prepare(draft) shouldBe PrepareResult.Refused(RequestRefusal.No4k)
			seerr.enabled4k = true
			client.connect()
			client.requests.prepare(draft) shouldBe PrepareResult.Refused(RequestRefusal.NotPermitted)
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_REQUEST_4K))
			client.connect()
			submit(draft).shouldBeInstanceOf<SubmitResult.Created>().request.is4k shouldBe true
		}
	}

	test("the quota is checked before the write and believed after it") {
		tvTest {
			seerr.setAccount(MAYA.copy(movieLimit = 1, seasonLimit = 3))
			linked()
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
			submit(nightjar) shouldBe
				refused(RequestRefusal.QuotaExceeded(Quota(limit = 1, days = 7, used = 1, remaining = 0, restricted = true)))
			submit(northwind(1, 2)).shouldBeInstanceOf<SubmitResult.Created>()
			posts().size shouldBe 2

			// Seerr does not tell the numbers: the request goes out, and Seerr decides.
			repeat(2) { seerr.failNext("user/", Fault.Answer(500, """{"message":"x"}""")) }
			submit(nightjar) shouldBe refused(RequestRefusal.QuotaExceeded(null))
			posts().size shouldBe 3
		}
	}

	test("only seasons that would be new count against the quota") {
		tvTest {
			seerr.setAccount(MAYA.copy(seasonLimit = 2))
			linked()
			seerr.complete(seerr.addRequest(JONAS.id, "tv", 501, listOf(1)))
			// One more than is left.
			submit(RequestDraft.series(501, setOf(0, 1, 2, 3))) shouldBe
				refused(RequestRefusal.QuotaExceeded(Quota(limit = 2, days = 7, used = 0, remaining = 2, restricted = false)))
			submit(northwind(1, 2, 3)).shouldBeInstanceOf<SubmitResult.Created>().request.seasons.map { it.number } shouldBe listOf(2, 3)
		}
	}

	test("where Seerr takes whole series only, the rest of the series has to come along") {
		tvTest {
			linked()
			seerr.complete(seerr.addRequest(JONAS.id, "tv", 501, listOf(1)))
			// Switched after the last look at the settings.
			seerr.partialRequests = false
			submit(northwind(2)) shouldBe refused(RequestRefusal.SeriesIncomplete(missing = setOf(3)))
			seerr.failNext("tv/501", Fault.NoConnection)
			submit(northwind(2)).shouldBeInstanceOf<SubmitResult.Refused>().reason.shouldBeInstanceOf<SeerrFailure.Access>()
			posts().shouldBeEmpty()
			// Specials are never owed.
			submit(northwind(2, 3)).shouldBeInstanceOf<SubmitResult.Created>()
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}

	test("settings are read again right before the write") {
		tvTest {
			seerr.enabled4k = true
			seerr.setAccount(MAYA.copy(permissions = FakeAccount.PERMISSION_REQUEST or FakeAccount.PERMISSION_REQUEST_4K))
			linked()
			val confirmation = prepare(RequestDraft.movie(501, is4k = true))
			seerr.enabled4k = false
			client.requests.submit(confirmation) shouldBe refused(RequestRefusal.No4k)
			state.shouldBeInstanceOf<SeerrState.Linked>().settings.movie4kEnabled shouldBe false
			posts().shouldBeEmpty()
		}
	}

	test("Seerr's refusals keep their meaning") {
		tvTest {
			linked()
			seerr.addRequest(JONAS.id, "movie", 501)
			submit(saltAndIron) shouldBe refused(RequestRefusal.AlreadyRequested)
			seerr.addRequest(JONAS.id, "tv", 501, listOf(1))
			submit(northwind(1)) shouldBe refused(RequestRefusal.NothingToRequest)
			seerr.blocklist("movie", 502)
			submit(nightjar) shouldBe refused(RequestRefusal.Blocklisted)

			suspend fun answer(code: Int, body: String): SubmitResult {
				seerr.failNext("request", Fault.Answer(code, body))
				return submit(RequestDraft.movie(503))
			}
			answer(500, """{"message":"[TMDB] Failed to fetch"}""") shouldBe
				refused(SeerrFailure.ServerError(500, "[TMDB] Failed to fetch"))
			answer(500, """{"message":"GET http://radarr:7878/?apikey=1 failed"}""") shouldBe refused(SeerrFailure.ServerError(500, null))
			answer(403, """{"message":"invalid csrf token"}""") shouldBe refused(SeerrFailure.ServerError(403, null))
			answer(403, """{"message":"You do not have permission to make movie requests."}""") shouldBe
				refused(RequestRefusal.NotPermitted)
			answer(401, "{}") shouldBe refused(SeerrFailure.Access(AccessProblem.GateBlocked(GateAnswer.UNAUTHORIZED)))
		}
	}

	test("a session that ends between check and write is not taken for a missing permission") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			seerr.beforeCall = { if (it.method == "POST") seerr.expireSessions() }
			// The fake reads the session before the hook, so the answer Seerr would give is staged.
			seerr.failNext("request", Fault.Answer(403, """{"status":403,"error":"You do not have permission to access this endpoint"}"""))
			client.requests.submit(confirmation) shouldBe refused(SeerrFailure.SessionExpired)
		}
	}

	test("a caller that goes away does not break off a write that is on its way") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			lateinit var press: Job
			seerr.beforeCall = { if (it.method == "POST") press.cancel() }
			press = scope.launch { client.requests.submit(confirmation) }
			scope.advanceUntilIdle()
			seerr.requestCount(MAYA.id) shouldBe 1
			// The answer arrived, so nothing is left open.
			submit(saltAndIron) shouldBe refused(RequestRefusal.AlreadyRequested)
		}
	}

	test("a caller that goes away during the checks prevents the write") {
		tvTest {
			linked()
			val confirmation = prepare(saltAndIron)
			lateinit var press: Job
			seerr.beforeCall = { if (it.path == "auth/me") press.cancel() }
			press = scope.launch { client.requests.submit(confirmation) }
			scope.advanceUntilIdle()
			posts().shouldBeEmpty()
			seerr.beforeCall = {}
			submit(saltAndIron).shouldBeInstanceOf<SubmitResult.Created>()
		}
	}
})
