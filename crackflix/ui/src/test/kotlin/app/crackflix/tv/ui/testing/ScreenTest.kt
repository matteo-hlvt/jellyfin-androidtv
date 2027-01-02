package app.crackflix.tv.ui.testing

import android.graphics.Bitmap
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalLayoutDirection
import app.crackflix.tv.ui.component.LocalFixedTime
import app.crackflix.tv.ui.shell.CrackflixShell
import app.crackflix.tv.ui.shell.CrackflixWindow
import app.crackflix.tv.ui.shell.ProfileBadge
import app.crackflix.tv.ui.shell.RailDestination
import app.crackflix.tv.ui.theme.CrackflixAppearance
import app.crackflix.tv.ui.theme.CrackflixTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.time.ZoneOffset
import java.time.ZonedDateTime
import java.util.concurrent.TimeUnit

/**
 * Renders a screen at 1920 × 1080 and drives it with the remote. Regions and items are addressed by the test tag that
 * `Modifier.focusItem` sets: "<group>:<key>".
 */
@RunWith(RobolectricTestRunner::class)
abstract class ScreenTest {
	@get:Rule
	val compose = createAndroidComposeRule<ComponentActivity>()

	/** Rail destinations opened since the screen was shown. */
	protected val railSelections = mutableListOf<RailDestination>()

	/** Whether BACK has reached the system. */
	private var hasLeft = false

	/** Shows [content] inside the shell with the rail. */
	protected fun showInShell(
		selected: RailDestination?,
		isRoot: Boolean = true,
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
		content: @Composable () -> Unit,
	) = show(appearance, direction) {
		CrackflixShell(selected, ProfileBadge("Sander"), isRoot, onSelect = { railSelections += it }) { content() }
	}

	/** Shows [content] without the rail, for sign-in and the player. */
	protected fun showInWindow(
		appearance: CrackflixAppearance = CrackflixAppearance(),
		direction: LayoutDirection = LayoutDirection.Ltr,
		content: @Composable () -> Unit,
	) = show(appearance, direction) { CrackflixWindow { content() } }

	private fun show(appearance: CrackflixAppearance, direction: LayoutDirection, content: @Composable () -> Unit) {
		// Before the content, so it only hears of what nothing in there handled.
		compose.runOnUiThread { compose.activity.onBackPressedDispatcher.addCallback { hasLeft = true } }
		compose.setContent {
			CrackflixTheme(appearance) {
				CompositionLocalProvider(LocalFixedTime provides DesignTime, LocalLayoutDirection provides direction, content = content)
			}
		}
		settle()
	}

	/** Lets animations, debounced updates and focus requests finish. */
	protected fun settle(millis: Long = 1_000) {
		compose.waitForIdle()
		compose.mainClock.advanceTimeBy(millis)
		// The clock of the television, which also makes it draw.
		shadowOf(Looper.getMainLooper()).idleFor(millis, TimeUnit.MILLISECONDS)
		compose.waitForIdle()
	}

	/** Presses [key] on the remote and lets the screen settle. */
	protected fun press(key: Key) {
		compose.runOnUiThread {
			val now = SystemClock.uptimeMillis()
			for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
				compose.activity.dispatchKeyEvent(KeyEvent(now, now, action, key.nativeKeyCode, 0))
			}
		}
		settle(600)
	}

	protected fun up(times: Int = 1) = repeat(times) { press(Key.DirectionUp) }
	protected fun down(times: Int = 1) = repeat(times) { press(Key.DirectionDown) }
	protected fun left(times: Int = 1) = repeat(times) { press(Key.DirectionLeft) }
	protected fun right(times: Int = 1) = repeat(times) { press(Key.DirectionRight) }
	protected fun select() = press(Key.DirectionCenter)

	/**
	 * Presses BACK as the remote does, and holds it until it has repeated [repeats] times. Returns false when nothing handled it,
	 * which on a television leaves the app.
	 */
	protected fun back(repeats: Int = 0): Boolean {
		hasLeft = false
		compose.runOnUiThread {
			for (count in 0..repeats) compose.activity.dispatchKeyEvent(KeyEvent(0, 0, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_BACK, count))
			compose.activity.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_BACK))
		}
		settle(400)
		return !hasLeft
	}

	/** Test tag of the item that has focus. */
	protected val focused: String?
		get() = compose.onAllNodes(isFocused()).fetchSemanticsNodes()
			.mapNotNull { it.config.getOrNull(SemanticsProperties.TestTag) }
			.lastOrNull()

	/** Where the item with this test tag starts, in pixels. */
	protected fun positionOf(tag: String) = compose.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().positionInRoot

	protected fun assertFocused(tag: String) = assertEquals("focused item", tag, focused)

	/** Saves the current screen to `build/screenshots`. */
	protected fun capture(name: String) {
		val file = File("build/screenshots/$name.png")
		file.parentFile?.mkdirs()
		val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
		file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
		assertEquals("screenshot size", "1920x1080", "${bitmap.width}x${bitmap.height}")
	}

	companion object {
		/** The time every drawing shows. */
		val DesignTime: ZonedDateTime = ZonedDateTime.of(2026, 7, 30, 21, 40, 0, 0, ZoneOffset.UTC)
	}
}
