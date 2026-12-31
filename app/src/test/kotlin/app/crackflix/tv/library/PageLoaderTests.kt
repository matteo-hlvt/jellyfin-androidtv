package app.crackflix.tv.library

import app.crackflix.tv.FakeLibrary
import app.crackflix.tv.TestClock
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.androidtv.data.model.DataRefreshService
import java.time.Duration
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class PageLoaderTests : FunSpec({
	class Page(scope: TestScope, onLoad: suspend () -> Unit = {}) {
		val library = FakeLibrary()
		val clock = TestClock()
		val refresh = DataRefreshService()
		var loads = 0
		val loader = PageLoaderFactory(library, refresh, clock).create(scope.backgroundScope) {
			loads++
			onLoad()
		}
	}

	test("it loads when the page is shown, and not again for a page that returns soon") {
		runTest {
			val page = Page(this)
			runCurrent()
			page.loads shouldBe 0
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 1

			page.loader.onHide()
			page.clock.advance(Duration.ofMinutes(4))
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 1
		}
	}

	test("a page that was away for long loads again") {
		runTest {
			val page = Page(this)
			page.loader.onShow()
			runCurrent()
			page.clock.advance(Duration.ofMinutes(5))
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 2
		}
	}

	test("playing something, or marking it, makes other pages outdated") {
		runTest {
			val page = Page(this)
			page.loader.onShow()
			runCurrent()
			page.loader.onHide()
			page.clock.advance(Duration.ofSeconds(30))
			page.refresh.lastPlayback = page.clock.instant()
			page.clock.advance(Duration.ofSeconds(1))
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 2
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 2
		}
	}

	test("a burst of changes on the server reloads a visible page once") {
		runTest {
			val page = Page(this)
			page.loader.onShow()
			runCurrent()
			repeat(5) { page.library.changes.emit(Unit) }
			advanceTimeBy(2.seconds)
			page.loads shouldBe 2
		}
	}

	test("a hidden page waits until it is shown") {
		runTest {
			val page = Page(this)
			page.loader.onShow()
			runCurrent()
			page.loader.onHide()
			page.library.changes.emit(Unit)
			advanceTimeBy(2.seconds)
			page.loads shouldBe 1
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 2
		}
	}

	test("loads never overlap, and what changes during one is picked up after it") {
		runTest {
			val answer = CompletableDeferred<Unit>()
			var running = 0
			val page = Page(this) {
				running++
				running shouldBe 1
				answer.await()
				running--
			}
			page.loader.onShow()
			runCurrent()
			repeat(3) { page.loader.reload() }
			runCurrent()
			page.loads shouldBe 1
			answer.complete(Unit)
			runCurrent()
			page.loads shouldBe 2
		}
	}

	test("a load that failed in part is repeated on the next visit") {
		runTest {
			lateinit var page: Page
			page = Page(this) { if (page.loads == 1) page.loader.invalidate() }
			page.loader.onShow()
			runCurrent()
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 2
			page.loader.onShow()
			runCurrent()
			page.loads shouldBe 2
		}
	}
})
