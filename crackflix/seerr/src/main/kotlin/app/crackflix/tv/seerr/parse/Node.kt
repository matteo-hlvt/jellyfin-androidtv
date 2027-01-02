package app.crackflix.tv.seerr.parse

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import java.time.DateTimeException
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime

private const val DATE_LENGTH = 10

/**
 * A forgiving view of a JSON object: whatever is missing, null or of another type reads as null, so one odd field of a newer
 * Seerr costs that field and not the page.
 */
internal class Node(private val json: JsonObject) {
	private fun primitive(name: String): JsonPrimitive? = (json[name] as? JsonPrimitive)?.takeIf { it !is JsonNull }

	/** Whether the field is absent or null, as opposed to present in an unexpected form. */
	fun lacks(name: String): Boolean = json[name].let { it == null || it is JsonNull }

	fun text(name: String): String? = primitive(name)?.takeIf { it.isString }?.content?.trim()?.ifEmpty { null }
	fun double(name: String): Double? = primitive(name)?.doubleOrNull?.takeIf { it.isFinite() }
	fun long(name: String): Long? = double(name)?.toLong()
	fun int(name: String): Int? = double(name)?.takeIf { it in Int.MIN_VALUE.toDouble()..Int.MAX_VALUE.toDouble() }?.toInt()
	fun bool(name: String): Boolean? = primitive(name)?.takeUnless { it.isString }?.booleanOrNull

	fun node(name: String): Node? = json[name].asNode()
	fun nodes(name: String): List<Node> = json[name].asNodes()
	fun ints(name: String): List<Int> = (json[name] as? JsonArray).orEmpty()
		.mapNotNull { (it as? JsonPrimitive)?.takeUnless { value -> value.isString }?.doubleOrNull?.toInt() }

	/** A calendar day. TMDB writes an empty text for "not known". */
	fun date(name: String): LocalDate? = text(name)?.take(DATE_LENGTH)?.let { text ->
		try {
			LocalDate.parse(text)
		} catch (_: DateTimeException) {
			null
		}
	}

	fun instant(name: String): Instant? = text(name)?.let { text ->
		try {
			OffsetDateTime.parse(text).toInstant()
		} catch (_: DateTimeException) {
			null
		}
	}
}

internal fun JsonElement?.asNode(): Node? = (this as? JsonObject)?.let(::Node)

internal fun JsonElement?.asNodes(): List<Node> = (this as? JsonArray).orEmpty().mapNotNull { it.asNode() }
