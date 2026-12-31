package app.crackflix.tv.seerr.fake

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.addJsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private const val PAGE_SIZE = 20

/** What stands behind the gate. Not thread-safe; [FakeSeerr] calls it one at a time. */
internal class FakeRoutes(private val server: FakeSeerr, private val now: () -> Instant) {
	private class Code(val code: String) {
		var approvedBy: String? = null
	}

	private val admin = FakeAccount(1, "ffffffffffffffffffffffffffffffff", "Admin", FakeAccount.PERMISSION_ADMIN)
	val accounts = listOf(admin, FakeSeerr.MAYA, FakeSeerr.JONAS)
		.associateByTo(sortedMapOf()) { it.id }

	/** Session id to account id. */
	val sessions = mutableMapOf<String, Int>()
	val catalog = FakeCatalog(now().atZone(ZoneOffset.UTC).toLocalDate())
	val library = FakeLibrary(catalog, now) { accounts[it] }
	private val requests = FakeRequestRoutes(server, catalog, library, accounts)
	private val codes = mutableMapOf<String, Code>()
	private var counter = 0

	fun approve(code: String, jellyfinUserId: String): Boolean {
		val entry = codes.values.firstOrNull { it.code == code } ?: return false
		entry.approvedBy = jellyfinUserId.replace("-", "").lowercase()
		return true
	}

	fun answer(call: FakeCall, body: String?): FakeAnswer {
		val parts = call.path.split("/")
		return when {
			call.path == "settings/public" -> ok(publicSettings())
			call.path == "status" -> ok(buildJsonObject { put("version", "3.4.0") })
			parts.first() == "auth" -> auth(call, parts.drop(1).joinToString("/"), body)
			else -> {
				val account = call.accountId?.let { accounts[it] } ?: return FORBIDDEN
				when (parts.first()) {
					"request" -> requests.answer(call, parts.getOrNull(1)?.toIntOrNull(), account, body)
					"user" -> requests.quota(parts[1].toInt(), account)
					"service" -> services(parts.drop(1))
					else -> browse(call, parts) ?: FakeAnswer.error(404, "Not found")
				}
			}
		}
	}

	private fun auth(call: FakeCall, path: String, body: String?): FakeAnswer = when (path) {
		"me" -> call.accountId?.let { accounts[it] }?.let { account ->
			ok(if (server.hideJellyfinId) JsonObject(account.toJson() - "jellyfinUserId") else account.toJson())
		} ?: FORBIDDEN

		"logout" -> {
			sessions.remove(call.cookies[FakeSeerr.SESSION_COOKIE])
			ok(buildJsonObject { put("status", "ok") })
		}

		"jellyfin/quickconnect/initiate" -> {
			counter++
			val secret = "5ec2e7".padEnd(32, '0') + counter.toString().padStart(4, '0')
			codes[secret] = Code((482_000 + counter).toString())
			ok(buildJsonObject { put("code", codes.getValue(secret).code); put("secret", secret) })
		}

		"jellyfin/quickconnect/check" -> codes[call.query["secret"]]
			?.let { ok(buildJsonObject { put("authenticated", it.approvedBy != null) }) }
			?: FakeAnswer.error(404, "Failed to check Quick Connect status")

		"jellyfin/quickconnect/authenticate" -> signIn(body)
		else -> FakeAnswer.error(404, "Not found")
	}

	private fun signIn(body: String?): FakeAnswer {
		val secret = body?.let { Json.parseToJsonElement(it).jsonObject["secret"]?.jsonPrimitive?.content }
		val user = codes.remove(secret)?.approvedBy ?: return FakeAnswer.error(401, "INVALID_CREDENTIALS")
		val account = server.signInAs?.let { accounts[it] }
			?: accounts.values.firstOrNull { it.jellyfinUserId == user }
			?: if (server.newAccountsAllowed) newAccount(user) else return FakeAnswer.error(403, "Access denied.")
		val session = "s%3Afake-session-${++counter}"
		sessions[session] = account.id
		val cookie = "${FakeSeerr.SESSION_COOKIE}=$session; Path=/; Expires=Tue, 01 Jan 2069 00:00:00 GMT; HttpOnly; Secure; SameSite=Lax"
		return FakeAnswer(200, account.toJson().toString(), headers = listOf("Set-Cookie" to cookie))
	}

	private fun newAccount(jellyfinUserId: String): FakeAccount {
		val id = accounts.lastKey() + 1
		return FakeAccount(id, jellyfinUserId, "Guest $id").also { accounts[id] = it }
	}

	private fun publicSettings() = buildJsonObject {
		put("initialized", true)
		put("applicationTitle", "Seerr")
		put("mediaServerType", server.mediaServerType)
		put("partialRequestsEnabled", server.partialRequests)
		put("enableSpecialEpisodes", true)
		put("movie4kEnabled", server.enabled4k)
		put("series4kEnabled", server.enabled4k)
		put("hideAvailable", false)
		put("newPlexLogin", server.newAccountsAllowed)
	}

	private fun browse(call: FakeCall, parts: List<String>): FakeAnswer? {
		val type = parts.first()
		val title = parts.getOrNull(1)?.toIntOrNull()?.let { catalog.find(type, it) }
		return when {
			type == "discover" -> discover(call, parts.drop(1).joinToString("/"))
			type == "search" -> search(call)
			type == "genres" -> ok(buildJsonArray {
				catalog.genres.forEach { (id, name) -> addJsonObject { put("id", id); put("name", name) } }
			})

			type == "person" -> person(parts[1].toIntOrNull(), withCredits = parts.size > 2)
			type != MOVIE && type != SERIES -> null
			title == null -> unknown(if (parts.getOrNull(2) == "season") "season" else if (type == MOVIE) "movie" else "series")
			parts.size == 2 -> ok(
				catalog.details(title, library.find(type, title.id)?.let { library.mediaJson(it, withRequests = true) })
			)

			parts[2] == "season" -> title.seasons.firstOrNull { it.number == parts[3].toInt() }?.let { ok(catalog.season(title, it)) }
				?: unknown("season")

			parts[2] == "recommendations" || parts[2] == "similar" ->
				list(call, catalog.titles.filter { it.type == type && it !== title })

			parts[2].startsWith("ratings") -> ratings(title)
			else -> null
		}
	}

	private fun person(id: Int?, withCredits: Boolean): FakeAnswer {
		val person = catalog.people.firstOrNull { it.id == id } ?: return unknown(if (withCredits) "combined credits" else "person")
		return ok(if (withCredits) catalog.personCredits(person, ::mediaOf) else catalog.person(person))
	}

	/** Seerr does not pass on that TMDB has no such page. It reports the same as when TMDB cannot be reached. */
	private fun unknown(what: String) = FakeAnswer.error(500, "Unable to retrieve $what.")

	private fun discover(call: FakeCall, path: String): FakeAnswer? {
		val movies = catalog.titles.filter { it.type == MOVIE }
		val series = catalog.titles.filter { it.type == SERIES }
		return when (path) {
			"trending" -> list(call, catalog.titles.filter { call.query["mediaType"] in listOf(null, "all", it.type) })
			"movies" -> list(call, movies.matching(call, "primaryReleaseDate"))
			"tv" -> list(call, series.matching(call, "firstAirDate"))
			"movies/upcoming" -> list(call, movies.filter { LocalDate.parse(it.date) > today() })
			"tv/upcoming" -> list(call, series.filter { LocalDate.parse(it.date) > today() })
			else -> null
		}
	}

	private fun List<FakeTitle>.matching(call: FakeCall, dateField: String): List<FakeTitle> {
		val query = call.query
		val genres = query["genre"].orEmpty().split(",").mapNotNull { it.toIntOrNull() }
		val found = filter { title ->
			title.genres.containsAll(genres) &&
				title.date >= query["${dateField}Gte"].orEmpty() &&
				query["${dateField}Lte"].let { it == null || title.date <= it } &&
				query["language"].let { it == null || it == title.language } &&
				title.score >= (query["voteAverageGte"]?.toDouble() ?: 0.0) &&
				title.votes >= (query["voteCountGte"]?.toInt() ?: 0)
		}
		val sorted = when (query["sortBy"]?.substringBefore(".")) {
			"primary_release_date", "first_air_date" -> found.sortedBy { it.date }
			"original_title" -> found.sortedBy { it.name }
			"vote_average" -> found.sortedBy { it.score }
			else -> found.sortedBy { it.votes }
		}
		return if (query["sortBy"].orEmpty().endsWith("asc")) sorted else sorted.reversed()
	}

	private fun search(call: FakeCall): FakeAnswer {
		val words = call.query["query"].orEmpty()
		val titles = catalog.titles.filter { it.name.contains(words, ignoreCase = true) }.map { catalog.listEntry(it, mediaOf(it)) }
		val people = catalog.people.filter { it.name.contains(words, ignoreCase = true) }.map(catalog::personEntry)
		return page(call, titles + people)
	}

	private fun list(call: FakeCall, titles: List<FakeTitle>) = page(call, titles.map { catalog.listEntry(it, mediaOf(it)) })

	private fun page(call: FakeCall, entries: List<JsonObject>): FakeAnswer {
		val page = call.query["page"]?.toInt() ?: 1
		return ok(buildJsonObject {
			put("page", page)
			put("totalPages", (entries.size + PAGE_SIZE - 1) / PAGE_SIZE)
			put("totalResults", entries.size)
			put("results", JsonArray(entries.drop((page - 1) * PAGE_SIZE).take(PAGE_SIZE)))
		})
	}

	private fun mediaOf(title: FakeTitle) = library.find(title.type, title.id)?.let { library.mediaJson(it, withRequests = false) }

	private fun ratings(title: FakeTitle): FakeAnswer {
		if (title.votes == 0) return FakeAnswer.error(404, "No ratings found.")
		val tomatoes = buildJsonObject {
			put("title", title.name)
			put("criticsScore", (title.score * 11).toInt())
			put("criticsRating", "Certified Fresh")
			put("audienceScore", (title.score * 10).toInt())
			put("url", "https://ratings.example.com/${title.id}")
		}
		return ok(if (title.type == SERIES) tomatoes else buildJsonObject {
			put("rt", tomatoes)
			putJsonObject("imdb") { put("criticsScore", title.score); put("criticsScoreCount", title.votes * 9) }
		})
	}

	private fun services(parts: List<String>): FakeAnswer {
		val name = if (parts.first() == "radarr") "Movies" else "Series"
		val server = buildJsonObject {
			put("id", 0)
			put("name", name)
			put("is4k", false)
			put("isDefault", true)
			put("activeProfileId", 4)
			put("activeDirectory", "/media/${name.lowercase()}")
		}
		if (parts.size == 1) return ok(JsonArray(listOf(server)))
		return ok(buildJsonObject {
			put("server", server)
			putJsonArray("profiles") {
				addJsonObject { put("id", 4); put("name", "HD-1080p") }
				addJsonObject { put("id", 6); put("name", "HD-720p") }
			}
			putJsonArray("rootFolders") {
				addJsonObject {
					put("id", 1)
					put("path", "/media/${name.lowercase()}")
					put("freeSpace", 2_400_000_000_000L)
					put("totalSpace", 8_000_000_000_000L)
				}
			}
		})
	}

	private fun today() = now().atZone(ZoneOffset.UTC).toLocalDate()

	companion object {
		val FORBIDDEN = FakeAnswer(403, """{"status":403,"error":"You do not have permission to access this endpoint"}""")

		fun ok(json: JsonElement) = FakeAnswer(200, json.toString())
	}
}
