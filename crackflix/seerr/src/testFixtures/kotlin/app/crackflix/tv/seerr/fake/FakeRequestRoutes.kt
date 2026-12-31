package app.crackflix.tv.seerr.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** `/request` and quotas, with Seerr's order of checks and its texts. */
internal class FakeRequestRoutes(
	private val server: FakeSeerr,
	private val catalog: FakeCatalog,
	private val library: FakeLibrary,
	private val accounts: Map<Int, FakeAccount>,
) {
	fun answer(call: FakeCall, id: Int?, account: FakeAccount, body: String?): FakeAnswer = when {
		call.method == "POST" -> create(Json.parseToJsonElement(checkNotNull(body)).jsonObject, account)
		id == null -> list(call, account)
		else -> {
			val request = library.requests.firstOrNull { it.id == id }
			when {
				request == null -> FakeAnswer.error(404, "Request not found.")
				call.method == "DELETE" -> delete(request, account)
				request.ownerId != account.id && !account.maySeeAll() ->
					FakeAnswer.error(403, "You do not have permission to view this request.")

				else -> FakeRoutes.ok(library.requestJson(request))
			}
		}
	}

	fun quota(accountId: Int, asking: FakeAccount): FakeAnswer {
		if (accountId != asking.id && !asking.has(FakeAccount.PERMISSION_ADMIN)) {
			return FakeAnswer.error(403, "You do not have permission to view this user's request limits.")
		}
		val account = accounts[accountId] ?: return FakeAnswer.error(404, "Not found")
		return FakeRoutes.ok(buildJsonObject {
			for ((name, limit, used) in listOf(
				Triple("movie", account.movieLimit, used(account, MOVIE)),
				Triple("tv", account.seasonLimit, used(account, SERIES)),
			)) putJsonObject(name) {
				put("days", account.quotaDays)
				put("limit", limit)
				put("used", if (limit > 0) used else 0)
				if (limit > 0) put("remaining", (limit - used).coerceAtLeast(0))
				put("restricted", limit > 0 && used >= limit)
			}
		})
	}

	private fun used(account: FakeAccount, type: String) = library.requests
		.filter { it.ownerId == account.id && it.media.type == type && it.status != REQUEST_DECLINED }
		.sumOf { if (type == MOVIE) 1 else it.seasons.size }

	@Suppress("ReturnCount")
	private fun create(body: JsonObject, account: FakeAccount): FakeAnswer {
		if ("userId" in body || "requestedBy" in body) {
			return FakeAnswer.error(403, "You do not have permission to modify the request user.")
		}
		val type = body.getValue("mediaType").jsonPrimitive.content
		val tmdbId = body.getValue("mediaId").jsonPrimitive.int
		val is4k = body.getValue("is4k").jsonPrimitive.boolean
		if (!account.has(if (is4k) FakeAccount.PERMISSION_REQUEST_4K else FakeAccount.PERMISSION_REQUEST)) {
			return FakeAnswer.error(403, "You do not have permission to make ${if (type == MOVIE) "movie" else "series"} requests.")
		}
		val limit = if (type == MOVIE) account.movieLimit else account.seasonLimit
		val overQuota = FakeAnswer.error(403, if (type == MOVIE) "Movie Quota exceeded." else "Series Quota exceeded.")
		if (limit > 0 && used(account, type) >= limit) return overQuota
		if (catalog.find(type, tmdbId) == null) return FakeAnswer.error(500, "[TMDB] Failed to fetch details")
		val known = library.find(type, tmdbId)
		if (known?.status == MEDIA_BLOCKLISTED) return FakeAnswer.error(403, "This media is blocklisted.")

		val open = library.requests.filter {
			it.media === known && it.is4k == is4k && it.status != REQUEST_DECLINED && it.status != REQUEST_COMPLETED
		}
		if (type == MOVIE && open.isNotEmpty()) return FakeAnswer.error(409, "Request for this media already exists.")
		val taken = open.flatMap { it.seasons } + known?.seasons(is4k).orEmpty().filterValues { it != MEDIA_NOTHING }.keys
		val seasons = body["seasons"]?.jsonArray.orEmpty().map { it.jsonPrimitive.int } - taken.toSet()
		if (type == SERIES && seasons.isEmpty()) return FakeAnswer.error(202, "No seasons available to request")
		if (type == SERIES && limit > 0 && seasons.size > limit - used(account, type)) return overQuota

		val request = library.add(
			media = library.obtain(type, tmdbId),
			ownerId = server.recordRequestsAs ?: account.id,
			is4k = is4k,
			seasons = seasons,
			approved = account.has(FakeAccount.PERMISSION_AUTO_APPROVE, FakeAccount.PERMISSION_MANAGE_REQUESTS),
			serverId = body["serverId"]?.jsonPrimitive?.int,
			profileId = body["profileId"]?.jsonPrimitive?.int,
			rootFolder = body["rootFolder"]?.jsonPrimitive?.content,
		)
		val json = library.requestJson(request)
		return FakeAnswer(201, (if (server.hideOwner) JsonObject(json - "requestedBy") else json).toString())
	}

	private fun delete(request: FakeRequest, account: FakeAccount): FakeAnswer {
		val allowed = account.has(FakeAccount.PERMISSION_MANAGE_REQUESTS) ||
			(request.ownerId == account.id && request.status == REQUEST_PENDING)
		if (!allowed) return FakeAnswer.error(401, "You do not have permission to delete this request.")
		library.requests -= request
		request.media.change(request.is4k, MEDIA_NOTHING)
		request.seasons.forEach { request.media.seasons(request.is4k).remove(it) }
		return FakeAnswer(204, "")
	}

	private fun list(call: FakeCall, account: FakeAccount): FakeAnswer {
		val query = call.query
		val take = query["take"]?.toInt() ?: 10
		val skip = query["skip"]?.toInt() ?: 0
		val owner = query["requestedBy"]?.toInt()
		if (owner != null && owner != account.id && !account.maySeeAll()) {
			return FakeAnswer.error(403, "You do not have permission to view this user's requests.")
		}
		val scope = if (account.maySeeAll()) owner else account.id
		val found = library.requests
			.filter { (server.ignoreOwnerFilter || scope == null || it.ownerId == scope) && it.matches(query["filter"]) }
			.sortedByDescending { it.id }
		return FakeRoutes.ok(buildJsonObject {
			putJsonObject("pageInfo") {
				put("pages", (found.size + take - 1) / take)
				put("pageSize", take)
				put("results", found.size)
				put("page", skip / take + 1)
			}
			put("results", JsonArray(found.drop(skip).take(take).map { library.requestJson(it, profileName = "HD-1080p") }))
		})
	}

	private fun FakeRequest.matches(filter: String?): Boolean {
		val mediaStatus = media.status(is4k)
		return when (filter) {
			"approved" -> status == REQUEST_APPROVED
			"processing" -> status == REQUEST_APPROVED && mediaStatus < MEDIA_AVAILABLE
			"pending" -> status == REQUEST_PENDING
			"unavailable" -> status <= REQUEST_APPROVED && mediaStatus < MEDIA_AVAILABLE
			"failed" -> status == REQUEST_FAILED
			"completed" -> status == REQUEST_COMPLETED
			"available" -> status == REQUEST_COMPLETED && mediaStatus == MEDIA_AVAILABLE
			"deleted" -> false
			else -> true
		}
	}

	private fun FakeAccount.maySeeAll() = has(FakeAccount.PERMISSION_MANAGE_REQUESTS, FakeAccount.PERMISSION_REQUEST_VIEW)
}
