package app.crackflix.tv.requests

import app.crackflix.tv.id
import app.crackflix.tv.seerr.ActiveProfile
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.jellyfin.androidtv.auth.repository.Session
import org.jellyfin.androidtv.auth.repository.SessionRepositoryState

@OptIn(ExperimentalCoroutinesApi::class)
class SignedInProfileTests : FunSpec({
	test("nobody is signed in") {
		SignedInProfile(FakeSessions(), FakeUsers()).value shouldBe null
	}

	test("names the server and the user of the session") {
		val fakes = SignedInFakes()
		fakes.signIn(anna)
		fakes.profile.value shouldBe ActiveProfile(id(1).toString(), anna.id.toString(), "Anna", ready = true, loginId = 1)
	}

	test("nobody is ready while the app replaces the session") {
		val fakes = SignedInFakes()
		fakes.signIn(anna)

		fakes.sessions.state.value = SessionRepositoryState.SWITCHING_SESSION
		fakes.profile.value?.ready shouldBe false
		// The app announces the next user before their session.
		fakes.users.setCurrentUser(bram)
		fakes.profile.value?.ready shouldBe false
		fakes.sessions.state.value = SessionRepositoryState.READY
		fakes.profile.value?.ready shouldBe false

		fakes.sessions.currentSession.value = Session(bram.id, id(1), "token")
		fakes.profile.value?.userId shouldBe bram.id.toString()
		fakes.profile.value?.ready shouldBe true
	}

	test("a look at the session leaves the profile as it is, but not settled") {
		val fakes = SignedInFakes()
		fakes.signIn(anna)
		val before = fakes.profile.value

		fakes.sessions.state.value = SessionRepositoryState.RESTORING_SESSION
		fakes.profile.value shouldBe before?.copy(isSettled = false)
		fakes.sessions.state.value = SessionRepositoryState.READY
		fakes.profile.value shouldBe before
	}

	test("each sign-in counts as a new one, even of the same user") {
		val fakes = SignedInFakes()
		fakes.signIn(anna)
		val first = fakes.profile.value
		fakes.profile.value shouldBe first

		// Nobody looks in between.
		fakes.signOut()
		fakes.signIn(anna)
		fakes.profile.value shouldNotBe first
		fakes.profile.value shouldBe first?.copy(loginId = 2)
	}

	test("whoever follows the profile hears of every change once") {
		runTest(UnconfinedTestDispatcher()) {
			val fakes = SignedInFakes()
			val seen = mutableListOf<String?>()
			val follower = launch { fakes.profile.collect { profile -> seen += profile?.let { "${it.name} ${it.ready}" } } }

			fakes.signIn(anna)
			fakes.sessions.state.value = SessionRepositoryState.SWITCHING_SESSION
			fakes.signIn(bram)
			fakes.sessions.state.value = SessionRepositoryState.READY
			fakes.signOut()
			follower.cancel()

			seen.shouldContainExactly(null, "Anna true", "Anna false", " false", "Bram false", "Bram true", " false", null)
		}
	}
})
