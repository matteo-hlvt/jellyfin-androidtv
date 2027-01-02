package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.parse.TitleParser
import app.crackflix.tv.seerr.parse.asNodes
import app.crackflix.tv.seerr.parse.parseQuotas
import app.crackflix.tv.seerr.parse.parseService
import app.crackflix.tv.seerr.parse.parseServiceDetails
import app.crackflix.tv.seerr.parse.parseStandaloneRequest
import app.crackflix.tv.seerr.parse.requesterOf
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow

private const val PAGE_SIZE = 20

/** The requests, limits and choices of the account of the active profile, and nobody else's. */
class SeerrRequests internal constructor(
	private val calls: Calls,
	private val writer: RequestWriter,
	private val onEvent: (SeerrEvent) -> Unit,
	private val language: () -> String?,
) {
	/** Requests of the verified account, newest first. Whatever else Seerr might list is dropped. */
	suspend fun mine(filter: RequestFilter = RequestFilter.ALL, page: Int = 1): SeerrResult<Page<SeerrRequest>> =
		calls.perform { login -> mine(login, filter, page) }

	/**
	 * Like [mine], with titles and posters. The first value comes at once and may lack them, then they are filled in one by one.
	 * Titles stay known until the profile changes. A failure is the last value.
	 */
	fun mineWithTitles(filter: RequestFilter = RequestFilter.ALL, page: Int = 1): Flow<SeerrResult<Page<TitledRequest>>> = flow {
		val start = calls.current()
		val list = calls.perform(start) { login ->
			mapPage(mine(login, filter, page)) { TitledRequest(it, it.title?.let(login.titles::get)) }
		}
		emit(list)
		list.getOrNull()?.let { fillIn(it, start) }
	}

	/** Fills in what is missing in a [page] of [mineWithTitles], without asking for the list again. No value if there is nothing new. */
	fun withTitles(page: Page<TitledRequest>): Flow<SeerrResult<Page<TitledRequest>>> = flow { fillIn(page, calls.current()) }

	private suspend fun FlowCollector<SeerrResult<Page<TitledRequest>>>.fillIn(page: Page<TitledRequest>, start: Login?) {
		var titled = page
		for (key in titled.items.filter { it.summary == null }.mapNotNull { it.request.title }.distinct()) {
			when (val summary = calls.perform(start) { login -> summary(login, key) }) {
				is SeerrResult.Success -> {
					titled = titled.copy(items = titled.items.map { if (it.request.title == key) it.copy(summary = summary.value) else it })
					emit(SeerrResult.Success(titled))
				}

				is SeerrResult.Failure -> if (summary.failure !is SeerrFailure.NotFound && summary.failure !is SeerrFailure.ServerError) {
					// Nobody would answer the remaining ones either. The list itself is still good unless the profile is gone.
					if (summary.failure == SeerrFailure.ProfileChanged) emit(summary)
					return
				}
			}
		}
	}

	suspend fun quotas(): SeerrResult<Quotas> = calls.perform { login -> quotas(calls, login) }

	/** Radarr servers for movies, Sonarr servers for series. Needs [Permissions.mayChooseService]. */
	suspend fun services(type: MediaType): SeerrResult<List<DownloadService>> = advanced { login ->
		calls.read(login, ApiCall(Method.GET, listOf("service", type.service))) { ok, _ ->
			ok.answer.json.asNodes().mapNotNull(::parseService)
		}
	}

	/** Quality profiles and root folders with their free space. Needs [Permissions.mayChooseService]. */
	suspend fun serviceDetails(type: MediaType, serviceId: Int): SeerrResult<DownloadServiceDetails> = advanced { login ->
		calls.read(login, ApiCall(Method.GET, listOf("service", type.service, serviceId.toString()))) { ok, _ ->
			ok.node?.let(::parseServiceDetails)
		}
	}

	/**
	 * First step of a request: returns the question to put to the person. Sends nothing.
	 * Refuses right away what is known to be impossible for this account.
	 */
	fun prepare(draft: RequestDraft): PrepareResult = writer.prepare(draft)

	/**
	 * Second step, after the person confirmed. Checks settings, profile, account, permission and quota again and then sends the
	 * request once. A request that is already on its way is finished even if the caller is cancelled.
	 */
	suspend fun submit(confirmation: RequestConfirmation): SubmitResult = writer.submit(confirmation)

	/** Looks up what became of a request without a clear answer. */
	suspend fun refresh(request: UnresolvedRequest): RefreshResult = writer.refresh(request)

	/** Takes back a pending request of the active account, after checking with Seerr that it is one. */
	suspend fun cancel(requestId: Int): CancelResult = writer.cancel(requestId)

	private suspend fun mine(login: Login, filter: RequestFilter, page: Int): SeerrResult<Page<SeerrRequest>> {
		val list = { account: SeerrAccount ->
			val query = listOf(
				"take" to PAGE_SIZE.toString(),
				"skip" to ((page.coerceAtLeast(1) - 1) * PAGE_SIZE).toString(),
				"filter" to filter.wire,
				"sort" to "added",
				"requestedBy" to account.id.toString(),
			)
			ApiCall(Method.GET, listOf("request"), query)
		}
		return calls.readOwn(login, list) { ok, account ->
			val node = ok.node?.takeUnless { it.lacks("results") } ?: return@readOwn null
			val all = node.nodes("results")
			val own = all.filter { requesterOf(it) == account.id }
			if (own.size < all.size) onEvent(SeerrEvent.ForeignRequestsDropped(all.size - own.size))
			val info = node.node("pageInfo")
			Page(own.mapNotNull(::parseStandaloneRequest), page.coerceAtLeast(1), info?.int("pages") ?: 1, info?.int("results") ?: own.size)
		}
	}

	private suspend fun summary(login: Login, key: TitleKey): SeerrResult<TitleSummary> {
		login.titles[key]?.let { return SeerrResult.Success(it) }
		val query = listOfNotNull(language()?.let { "language" to it })
		val result = calls.read(login, ApiCall(Method.GET, key.path, query)) { ok, _ ->
			ok.node?.let { TitleParser.title(it, key.type) }?.let { TitleSummary(it.title, it.year, it.posterPath) }
		}
		if (result is SeerrResult.Success) login.titles.put(key, result.value)
		return result
	}

	private suspend fun <T : Any> advanced(block: suspend (Login) -> SeerrResult<T>): SeerrResult<T> = calls.perform { login ->
		val account = login.verified?.account
		if (account != null && !account.permissions.mayChooseService) {
			SeerrResult.Failure(SeerrFailure.PermissionDenied)
		} else {
			block(login)
		}
	}

	private val MediaType.service: String get() = if (this == MediaType.MOVIE) "radarr" else "sonarr"

	private fun <T, R> mapPage(result: SeerrResult<Page<T>>, transform: (T) -> R): SeerrResult<Page<R>> = when (result) {
		is SeerrResult.Failure -> result
		is SeerrResult.Success -> result.value.run {
			SeerrResult.Success(Page(items.map(transform), page, totalPages, totalResults))
		}
	}
}

sealed interface PrepareResult {
	data class Ready(val confirmation: RequestConfirmation) : PrepareResult
	data class Refused(val reason: RequestRefusal) : PrepareResult
}

internal suspend fun quotas(calls: Calls, login: Login): SeerrResult<Quotas> =
	calls.readOwn(login, { ApiCall(Method.GET, listOf("user", it.id.toString(), "quota")) }) { ok, _ -> ok.node?.let(::parseQuotas) }
