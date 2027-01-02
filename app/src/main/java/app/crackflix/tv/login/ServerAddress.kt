package app.crackflix.tv.login

/**
 * Takes user names and passwords out of the addresses in [text], for everything that is shown or logged. An address may contain them for
 * a server that asks for them before Jellyfin does.
 */
internal fun withoutCredentials(text: String): String = text.replace(Credentials, "")

/** Without a scheme only a name together with a password counts, because an @ has other meanings too. */
private val Credentials = Regex("""(?<=://)[^/?#\s"'<>]+@|(?<=^|[\s"'(])[^/?#:@\s"'<>]+:[^/?#\s"'<>]+@""")
