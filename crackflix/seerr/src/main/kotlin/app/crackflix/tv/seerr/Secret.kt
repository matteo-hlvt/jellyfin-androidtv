package app.crackflix.tv.seerr

/**
 * A value that must not reach logs, exceptions or crash reports: cookies, tokens, Quick Connect codes.
 * String conversion never shows it; [reveal] is the one way to read it.
 */
class Secret(private val value: String) {
	fun reveal(): String = value

	override fun equals(other: Any?): Boolean = other is Secret && other.value == value
	override fun hashCode(): Int = value.hashCode()
	override fun toString(): String = "Secret(redacted)"
}
