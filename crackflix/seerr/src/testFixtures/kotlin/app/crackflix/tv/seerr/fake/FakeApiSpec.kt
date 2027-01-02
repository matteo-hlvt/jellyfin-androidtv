package app.crackflix.tv.seerr.fake

import okhttp3.HttpUrl

/** Seerr checks every call against its API description and rejects parameters it does not list. So does the fake. */
internal object FakeApiSpec {
	private val paged = setOf("page", "language")
	private val shared = paged + setOf(
		"genre", "keywords", "excludeKeywords", "sortBy", "withRuntimeGte", "withRuntimeLte", "voteAverageGte", "voteAverageLte",
		"voteCountGte", "voteCountLte", "watchRegion", "watchProviders", "certification", "certificationGte", "certificationLte",
		"certificationCountry", "certificationMode",
	)

	private val allowed = listOf(
		"discover/trending" to paged + setOf("mediaType", "timeWindow"),
		"discover/(movies|tv)/upcoming" to paged,
		"discover/movies" to shared + setOf("studio", "primaryReleaseDateGte", "primaryReleaseDateLte"),
		"discover/tv" to shared + setOf("network", "firstAirDateGte", "firstAirDateLte", "status"),
		"search" to paged + "query",
		"(movie|tv)/\\d+/(recommendations|similar)" to paged,
		"(movie|tv|person)/\\d+" to setOf("language"),
		"person/\\d+/combined_credits" to setOf("language"),
		"tv/\\d+/season/\\d+" to setOf("language"),
		"genres/(movie|tv)" to setOf("language"),
		"request" to setOf("take", "skip", "filter", "sort", "sortDirection", "requestedBy", "mediaType"),
		"auth/jellyfin/quickconnect/check" to setOf("secret"),
	).map { (path, names) -> Regex(path) to names }

	private val reserved = Regex("""[:/?#\[\]@!$'()*+,;]""")

	fun violation(call: FakeCall, url: HttpUrl): String? {
		val names = allowed.firstOrNull { it.first.matches(call.path) }?.second.orEmpty()
		val unknown = call.query.keys.firstOrNull { it !in names }
		return when {
			unknown != null -> "Unknown query parameter '$unknown'"
			url.encodedQuery.orEmpty().split("&").any { reserved.containsMatchIn(it.substringAfter("=")) } ->
				"Parameter must be url encoded. Its value may not contain reserved characters."

			else -> null
		}
	}
}

internal class FakeAnswer(
	val code: Int,
	val body: String,
	val type: String = "application/json; charset=utf-8",
	val headers: List<Pair<String, String>> = emptyList(),
) {
	companion object {
		fun error(code: Int, message: String) = FakeAnswer(code, """{"message":"$message"}""")
	}
}
