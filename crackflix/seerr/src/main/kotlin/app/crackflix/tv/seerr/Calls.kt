package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall

/** The common frame of all operations: they belong to the login they started in and fail as a value when it ends. */
internal class Calls(private val logins: Logins, private val sessions: Sessions) {
	/**
	 * Runs [block] for one login. Nothing it returns gets out once that login is over.
	 *
	 * @param login An operation of several steps passes the one it started with, or its later steps would run for the next profile.
	 */
	suspend fun <T> perform(login: Login? = current(), block: suspend (Login) -> SeerrResult<T>): SeerrResult<T> {
		if (login == null) return SeerrResult.Failure(SeerrFailure.ProfileChanged)
		return try {
			logins.ensureCurrent(login)
			login.run { block(login) }.also { logins.ensureCurrent(login) }
		} catch (_: LoginEndedException) {
			SeerrResult.Failure(SeerrFailure.ProfileChanged)
		}
	}

	fun current(): Login? = logins.current()

	suspend fun fetch(login: Login, call: ApiCall): Outcome = sessions.call(login, call)

	/** @param parse Returns null if the answer makes no sense. */
	suspend fun <T : Any> read(call: ApiCall, parse: (Outcome.Ok, SeerrAccount) -> T?): SeerrResult<T> = perform { login ->
		read(login, call, parse)
	}

	suspend fun <T : Any> read(login: Login, call: ApiCall, parse: (Outcome.Ok, SeerrAccount) -> T?): SeerrResult<T> =
		when (val outcome = fetch(login, call)) {
			is Outcome.Failed -> SeerrResult.Failure(outcome.failure)
			is Outcome.Ok -> parse(outcome, outcome.account)?.let { SeerrResult.Success(it) }
				?: SeerrResult.Failure(SeerrFailure.UnexpectedAnswer)
		}

	/** For a call that names the account in its address. */
	suspend fun <T : Any> readOwn(login: Login, call: (SeerrAccount) -> ApiCall, parse: (Outcome.Ok, SeerrAccount) -> T?): SeerrResult<T> {
		val account = login.verified?.account ?: return SeerrResult.Failure(sessions.notVerified())
		return read(login, call(account), parse)
	}
}
