package app.crackflix.tv.ui.login

import android.graphics.BitmapFactory
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.component.LocalFixedTime
import app.crackflix.tv.ui.testing.ScreenTest
import app.crackflix.tv.ui.theme.CrackflixAppearance
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.File
import java.time.Duration

class QuickConnectScreenTest : ScreenTest() {
	private var state by mutableStateOf(
		QuickConnectState(
			LoginFixtures.frame,
			LoginFixtures.server,
			LoginFixtures.code("482917"),
			qrUrl = LoginFixtures.QrUrl,
			hasProfiles = true,
		),
	)
	private var time by mutableStateOf(DesignTime)
	private val events = mutableListOf<String>()
	private val actions = QuickConnectActions(
		onChangeServer = { events += "server" },
		onRetry = { events += "retry" },
		onShowProfiles = { events += "profiles" },
		onUsePassword = { events += "password" },
	)

	private fun show(appearance: CrackflixAppearance = CrackflixAppearance(), direction: LayoutDirection = LayoutDirection.Ltr) =
		showInWindow(appearance, direction) {
			CompositionLocalProvider(LocalFixedTime provides time) { QuickConnectScreen(state, actions) }
		}

	private fun update(change: QuickConnectState.() -> QuickConnectState) {
		state = state.change()
		settle()
	}

	/** What TalkBack says for the card. */
	private val description: String
		get() = compose.onNodeWithTag("code:code").fetchSemanticsNode().config.getOrNull(SemanticsProperties.ContentDescription)
			.orEmpty().joinToString()

	/** Reads the QR code off the whole screen, as a phone would. Null when there is none. */
	private fun scan(name: String): String? {
		capture(name)
		val screen = BitmapFactory.decodeFile(File("build/screenshots/$name.png").path)
		val pixels = IntArray(screen.width * screen.height).also { screen.getPixels(it, 0, screen.width, 0, 0, screen.width, screen.height) }
		val picture = RGBLuminanceSource(screen.width, screen.height, pixels)
		// The dark theme has a light code on a dark card, which phones turn around themselves.
		return listOf(picture, picture.invert()).firstNotNullOfOrNull {
			runCatching { QRCodeReader().decode(BinaryBitmap(HybridBinarizer(it))).text }.getOrNull()
		}
	}

	@Test
	fun matchesTheDesign() {
		show()
		assertFocused("code:code")
		assertEquals(LoginFixtures.QrUrl, scan("01-login-quick-connect"))
		assert("4 8 2 9 1 7" in description && "id.example.com/tv" in description)
	}

	@Test
	fun qrCodeStaysWhenItDoesNotCarryTheNumber() {
		show()
		update { copy(code = QuickConnectCode.Renewing()) }
		assertEquals(LoginFixtures.QrUrl, scan("01-login-qr-renewing"))
		update { copy(code = LoginFixtures.code("730164")) }
		assertEquals(LoginFixtures.QrUrl, scan("01-login-qr-renewed"))
	}

	@Test
	fun qrCodeCanCarryTheNumber() {
		state = state.copy(qrUrl = "https://tv.example.com/#code={code}")
		show()
		assertEquals("https://tv.example.com/#code=482917", scan("01-login-qr-with-code"))
		assert("tv.example.com" in description)
		// Nobody should end up with a number that is not valid any more
		update { copy(code = QuickConnectCode.Renewing()) }
		assertNull(scan("01-login-qr-with-code-renewing"))
		update { copy(code = LoginFixtures.code("730164")) }
		assertEquals("https://tv.example.com/#code=730164", scan("01-login-qr-with-code-renewed"))
	}

	@Test
	fun qrCodeCanLeadToAPageOfASite() {
		// The longest address that fits below the QR code
		state = state.copy(qrUrl = "https://cinema.example.com/quick-connect#code={code}")
		show()
		assertEquals("https://cinema.example.com/quick-connect#code=482917", scan("01-login-qr-page"))
		assert("cinema.example.com/quick-connect" in description)
	}

	@Test
	fun movesThroughOneColumn() {
		show()
		left()
		right()
		assertFocused("code:code")
		up()
		assertFocused("server:change")
		capture("01-login-change")
		up()
		left()
		assertFocused("server:change")
		select()
		down(2)
		assertFocused("options:profiles")
		capture("01-login-existing-profile")
		down()
		assertFocused("options:profiles")
		select()
		up()
		assertFocused("code:code")
		assertEquals(listOf("server", "profiles"), events)
		assertFalse(back())
	}

	@Test
	fun countsDownAndWaitsForTheNextCode() {
		show()
		time = DesignTime.plusSeconds(285)
		settle()
		capture("01-login-expiring")
		time = DesignTime.plusSeconds(292)
		settle()
		assertEquals("Getting a new code", description)
		capture("01-login-renewing")
		update { copy(code = LoginFixtures.code("730164", Duration.ofMinutes(12))) }
		assert("7 3 0 1 6 4" in description)
		assertFocused("code:code")
	}

	@Test
	fun withoutQrAddressTheCodeIsInTheMiddle() {
		state = state.copy(qrUrl = null, code = QuickConnectCode.Ready("K7QX2B9M"), hasProfiles = false)
		show()
		capture("01-login-code-only")
		select()
		down()
		assertFocused("code:code")
		assert("K 7 Q X 2 B 9 M" in description)
	}

	@Test
	fun codeStates() {
		state = state.copy(code = QuickConnectCode.Loading, server = LoginFixtures.server.copy(status = ServerStatus.Unknown))
		show()
		assertFocused("code:code")
		capture("01-login-loading")

		update {
			copy(
				code = QuickConnectCode.Failed("Couldn't reach tv.example.com. Check that the server is on and connected to the network."),
				server = server.copy(status = ServerStatus.Offline),
			)
		}
		capture("01-login-failed")
		select()
		assertEquals(listOf("retry"), events)

		update { copy(code = QuickConnectCode.Unavailable, offersPassword = true, server = LoginFixtures.server) }
		capture("01-login-unavailable")
		select()
		down()
		right()
		assertFocused("options:password")
		assertEquals(listOf("retry", "password"), events)

		update { copy(code = QuickConnectCode.SigningIn("Sander"), offersPassword = false) }
		assertFocused("options:profiles")
		capture("01-login-approved")
	}

	@Test
	fun rightToLeftAndLight() {
		show(CrackflixAppearance(light = true), LayoutDirection.Rtl)
		assertEquals(LoginFixtures.QrUrl, scan("01-login-light-rtl"))
	}
}
