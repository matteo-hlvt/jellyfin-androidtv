package app.crackflix.tv.requests

import app.crackflix.tv.id
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.seerr.Secret
import app.crackflix.tv.server.FakeJellyfin
import app.crackflix.tv.testApi
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import org.jellyfin.androidtv.auth.model.AuthenticationStoreServer
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.sdk.model.DeviceInfo
import java.util.UUID

class SessionApproverTests : FunSpec({
	class World : AutoCloseable {
		val jellyfin = FakeJellyfin().start()
		val people = SignedInFakes()
		private val servers = mockk<AuthenticationStore> {
			every { getServer(any()) } returns null
			every { getServer(id(1)) } returns AuthenticationStoreServer(name = "Fixture", address = jellyfin.url, version = "10.11.11")
		}
		val approver = SessionApprover(people.sessions, servers, DeviceInfo("tv", "Television")) { address, token, _ -> testApi(address, token) }

		suspend fun approve(user: UUID, server: UUID = id(1)) =
			approver.approve(ProfileKey.of(server.toString(), user.toString())!!, Secret("123456"))

		override fun close() = jellyfin.close()
	}

	test("approves with the session of the profile that asked") {
		World().use { world ->
			world.people.signIn(anna)
			world.approve(anna.id) shouldBe true
			world.jellyfin.approvedCodes.shouldContainExactly("123456" to anna.id)
			world.jellyfin.requests.shouldContainExactly("POST /QuickConnect/Authorize?code=123456")
		}
	}

	test("approves nothing for anybody else") {
		World().use { world ->
			world.approve(anna.id) shouldBe false
			world.people.signIn(bram)
			world.approve(anna.id) shouldBe false
			world.approve(bram.id, server = id(2)) shouldBe false
			world.jellyfin.requests.shouldBeEmpty()
		}
	}

	test("approves nothing while the app changes the session") {
		World().use { world ->
			world.people.signIn(anna)
			world.people.sessions.state.value = SessionRepositoryState.SWITCHING_SESSION
			world.approve(anna.id) shouldBe false
			world.jellyfin.requests.shouldBeEmpty()
		}
	}

	test("a refusal and a server without answer count as not approved") {
		World().use { world ->
			world.people.signIn(anna)
			world.jellyfin.acceptsCode = { _, _ -> false }
			world.approve(anna.id) shouldBe false
			world.jellyfin.isOffline = true
			world.approve(anna.id) shouldBe false
		}
	}
})
