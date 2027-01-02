package app.crackflix.tv.logging

import app.crackflix.tv.login.withoutCredentials
import timber.log.Timber

/**
 * Writes to the log of the system, without anything that lets a reader act as the user. The SDK logs the address of every request, and
 * some addresses carry a code or a secret. Crash reports can include this log.
 */
class RedactingTree : Timber.DebugTree() {
	override fun log(priority: Int, tag: String?, message: String, t: Throwable?) = super.log(priority, tag, redact(message), t)
}

/** Takes passwords and the values of confidential parameters out of every address in [message]. */
internal fun redact(message: String): String = withoutCredentials(message).replace(Confidential, "$1***")

private val Confidential = Regex("""([?&](?:secret|code|token|access_?token|api_?key|password|pw)=)[^&#\s"'<>]+""", RegexOption.IGNORE_CASE)
