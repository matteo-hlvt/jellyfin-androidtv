package app.crackflix.tv.ui.login

import app.crackflix.tv.ui.testing.ScreenTest
import java.time.Duration

/** Sample data for the sign-in screens. */
object LoginFixtures {
	val frame = LoginFrame(footer = listOf("Crackflix", "3.1.0"), byline = Byline("by example.com"))
	val server = ServerBadge("CRACKFLIX", "tv.example.com", ServerStatus.Online(2))
	const val QrUrl = "https://id.example.com/tv?from=living-room"

	fun code(value: String, left: Duration = Duration.ofSeconds(292)) =
		QuickConnectCode.Ready(value, ScreenTest.DesignTime.toInstant() + left, Duration.ofSeconds(456))

	val profiles = listOf(
		SavedProfile("sander", "Sander", caption = "Admin", hue = 207),
		SavedProfile("maya", "Maya", hue = 258),
		SavedProfile("kids", "Kids", caption = "TV-PG max", hue = 160),
	)

	val savedServers = listOf(
		ServerEntry("home", "CRACKFLIX", "tv.example.com", ServerStatus.Online(2), isCurrent = true),
		ServerEntry("cabin", "Cabin", "192.168.1.20:8096", ServerStatus.Offline),
	)

	fun found(count: Int) = List(count) { ServerEntry("found-$it", "Server ${it + 1}", "192.168.1.${30 + it}:8096") }
}
