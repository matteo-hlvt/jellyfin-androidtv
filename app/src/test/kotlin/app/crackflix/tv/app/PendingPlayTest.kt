package app.crackflix.tv.app

import android.view.KeyEvent.KEYCODE_BACK
import android.view.KeyEvent.KEYCODE_DPAD_CENTER
import android.view.KeyEvent.KEYCODE_DPAD_DOWN
import android.view.KeyEvent.KEYCODE_DPAD_RIGHT
import app.crackflix.tv.TicksPerMinute
import app.crackflix.tv.userData
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CountDownLatch

/** Play on a server that takes its time: what happens until it answers. */
class PendingPlayTest : PlayerTest() {
	private val movies = jellyfin.library.movies.take(2)
	private val first = movies.first()
	private val answer = CountDownLatch(1)

	/** Whether the server keeps quiet about [first], which it does as soon as somebody wants to play it. */
	@Volatile
	private var isSlow = false

	@Before
	fun startHome() {
		jellyfin.resume = movies.map { it.id }
		movies.forEach { jellyfin.watched[jellyfin.userA.id to it.id] = userData(position = 30 * TicksPerMinute) }
		jellyfin.beforeAnswer = { if (isSlow && it.startsWith("GET /Items/${first.id}") && "Images" !in it) answer.await() }
		openApp()
		waitForFocus("row-resume:${first.id}")
		waitFor("the details of the focused card") { requestsFor("/Items/${first.id}") > 0 }
		isSlow = true
	}

	@After
	fun release() = answer.countDown()

	private fun requestsFor(path: String) = jellyfin.requests.count { path in it }

	/** Lets the server answer, and gives whatever was waiting for that enough time to open. */
	private fun answer() {
		isSlow = false
		answer.countDown()
		repeat(20) {
			Thread.sleep(50)
			settle()
		}
	}

	@Test
	fun theLastTitleSomebodyWantsToPlayIsTheOneThatPlays() {
		press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForPicture(movies[1])
		answer()
		waitForPicture(movies[1])
		assertEquals(0, requestsFor("/Items/${first.id}/PlaybackInfo"))
	}

	@Test
	fun backTakesPlayBack() {
		press(KEYCODE_DPAD_CENTER, KEYCODE_BACK)
		assertEquals("rail:Home", focused)
		answer()
		assertEquals("rail:Home", focused)
		assertNull(controller)
	}

	@Test
	fun nothingPlaysOverAnotherPage() {
		press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_DOWN, KEYCODE_DPAD_RIGHT, KEYCODE_DPAD_CENTER)
		waitForFocus("actions:play")
		answer()
		assertEquals("actions:play", focused)
		assertNull(controller)
	}

	@Test
	fun aDoublePressPlaysOnce() {
		val asked = requestsFor("/Items/${first.id}")
		press(KEYCODE_DPAD_CENTER, KEYCODE_DPAD_CENTER)
		assertEquals(asked + 1, requestsFor("/Items/${first.id}"))
		answer()
		waitForPicture(first)
		assertEquals(1, requestsFor("/Items/${first.id}/PlaybackInfo"))
	}
}
