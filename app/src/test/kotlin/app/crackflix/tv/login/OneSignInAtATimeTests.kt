package app.crackflix.tv.login

import app.crackflix.tv.id
import app.crackflix.tv.requests.FakeSessions
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.androidtv.auth.model.AuthenticateMethod
import org.jellyfin.androidtv.auth.model.AuthenticatedState
import org.jellyfin.androidtv.auth.model.LoginState
import org.jellyfin.androidtv.auth.model.QuickConnectAuthenticateMethod
import org.jellyfin.androidtv.auth.model.RequireSignInState
import org.jellyfin.androidtv.auth.model.Server
import org.jellyfin.androidtv.auth.model.User
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.Session

@OptIn(ExperimentalCoroutinesApi::class)
class OneSignInAtATimeTests : FunSpec({
	class SignIns(private val scope: TestScope) : AuthenticationRepository {
		private val sessions = FakeSessions()
		private val signIns = OneSignInAtATime(this, sessions)

		/** The secrets of the sign-ins that reached the server, and what it says to each of them. */
		val started = mutableListOf<String>()
		val answers = mapOf("first" to CompletableDeferred<LoginState>(), "second" to CompletableDeferred())

		/** What the pages heard about the second one. */
		val second = mutableListOf<LoginState>()

		fun start(secret: String) = scope.launch {
			val results = signIns.authenticate(Server(id(1), "Home", "https://1.example.org"), QuickConnectAuthenticateMethod(secret)).toList()
			if (secret == "second") second += results
		}.also { scope.runCurrent() }

		fun answer(secret: String, state: LoginState) {
			answers.getValue(secret).complete(state)
			scope.runCurrent()
		}

		override fun authenticate(server: Server, method: AuthenticateMethod) = flow {
			val secret = (method as QuickConnectAuthenticateMethod).secret
			started += secret
			val answer = answers.getValue(secret).await()
			if (answer == AuthenticatedState) sessions.currentSession.value = Session(id(1), server.id, secret)
			emit(answer)
		}

		override fun logout(user: User) = error("Not used")
		override fun getUserImageUrl(server: Server, user: User) = error("Not used")
	}

	test("whoever comes second stays out once the first is in") {
		runTest {
			val signIns = SignIns(this)
			signIns.start("first")
			signIns.start("second")
			signIns.answer("first", AuthenticatedState)
			signIns.started shouldContainExactly listOf("first")
			signIns.second.shouldBeEmpty()
		}
	}

	test("whoever comes second goes on when the first does not get in") {
		runTest {
			val signIns = SignIns(this)
			signIns.start("first")
			signIns.start("second")
			signIns.answer("first", RequireSignInState)
			signIns.started shouldContainExactly listOf("first", "second")
			signIns.answer("second", AuthenticatedState)
			signIns.second shouldContainExactly listOf(AuthenticatedState)
		}
	}

	test("whoever comes second goes on when the first turns back") {
		runTest {
			val signIns = SignIns(this)
			val first = signIns.start("first")
			signIns.start("second")
			signIns.started shouldContainExactly listOf("first")
			first.cancel()
			runCurrent()
			signIns.started shouldContainExactly listOf("first", "second")
			signIns.answer("second", AuthenticatedState)
		}
	}
})
