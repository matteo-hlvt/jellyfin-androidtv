package app.crackflix.tv.seerr.http

import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.GateAnswer
import app.crackflix.tv.seerr.SeerrOrigin
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** What came back for one call, before anybody interprets it. */
internal sealed interface Reply {
	/** Seerr itself answered. [json] is null for an empty body. */
	class Answer(val code: Int, val json: JsonElement?) : Reply {
		val isSuccess: Boolean get() = code in 200..299

		override fun toString(): String = "Answer($code)"
	}

	/** @property maybeProcessed Seerr may have received and executed the call even though no usable answer arrived. */
	class NoAnswer(val problem: AccessProblem, val maybeProcessed: Boolean) : Reply {
		override fun toString(): String = "NoAnswer($problem)"
	}
}

/** The parts of a response that tell Seerr, the gate and strangers apart. */
internal class RawResponse(val code: Int, val contentType: String?, val location: String?, val body: String)

private val gatewayErrors = 502..504
private val loginPath = Regex("""^/(oauth2|login|signin|sign_in|auth/realms|realms)(/|$)""")
private val html = Regex("""^\s*<(!doctype|html|head|body)""", RegexOption.IGNORE_CASE)

internal fun classify(response: RawResponse, origin: SeerrOrigin): Reply {
	val code = response.code
	if (code in 300..399) return redirect(response.location, origin)

	val isHtml = response.contentType.orEmpty().startsWith("text/html", ignoreCase = true) || html.containsMatchIn(response.body)
	val element = if (isHtml) null else parse(response.body)
	val hasContent = element is JsonObject && element.isNotEmpty()

	return when {
		// Seerr always explains its 401 and 403; the gate answers with an empty object or its sign-in page.
		(code == 401 || code == 403) && !hasContent ->
			gate(if (isHtml) GateAnswer.SIGN_IN_PAGE else GateAnswer.UNAUTHORIZED)

		// A gateway error says nothing about what Seerr did with the call.
		code in gatewayErrors || (code >= 500 && !hasContent) -> Reply.NoAnswer(AccessProblem.Down(code), maybeProcessed = true)
		isHtml && code in 200..299 -> gate(GateAnswer.SIGN_IN_PAGE)
		code in 200..299 && element == null && response.body.isNotBlank() ->
			Reply.NoAnswer(AccessProblem.NotSeerr, maybeProcessed = true)

		code >= 400 && !hasContent -> Reply.NoAnswer(AccessProblem.NotSeerr, maybeProcessed = false)
		else -> Reply.Answer(code, element)
	}
}

private fun redirect(location: String?, origin: SeerrOrigin): Reply {
	val target = location?.let(origin.url::resolve)
	val leadsToSignIn = target != null && (!origin.owns(target) || loginPath.containsMatchIn(target.encodedPath))
	return if (leadsToSignIn) gate(GateAnswer.REDIRECT) else Reply.NoAnswer(AccessProblem.NotSeerr, maybeProcessed = false)
}

private fun gate(answer: GateAnswer) = Reply.NoAnswer(AccessProblem.GateBlocked(answer), maybeProcessed = false)

private fun parse(body: String): JsonElement? = if (body.isBlank()) {
	null
} else {
	try {
		// Seerr answers with objects and lists only. The parser would also take a bare word for a value.
		Json.parseToJsonElement(body).takeUnless { it is JsonPrimitive }
	} catch (_: SerializationException) {
		null
	}
}
