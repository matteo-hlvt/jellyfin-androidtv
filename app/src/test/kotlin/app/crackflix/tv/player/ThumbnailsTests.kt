package app.crackflix.tv.player

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.crackflix.tv.item
import app.crackflix.tv.item.source
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import io.mockk.mockk
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.TrickplayInfoDto

class ThumbnailsTests : FunSpec({
	/** Ten seconds between pictures, in sheets of ten by ten. */
	val info = TrickplayInfoDto(
		width = 320,
		height = 180,
		tileWidth = 10,
		tileHeight = 10,
		thumbnailCount = 550,
		interval = 10_000,
		bandwidth = 1,
	)
	val sheetLength = 1_000_000L

	class Server(test: TestScope, info: TrickplayInfoDto, private val answer: suspend (Int) -> ImageBitmap?) {
		val requests = mutableListOf<Int>()
		val thumbnails = Thumbnails(info, test.backgroundScope) { sheet ->
			requests += sheet
			answer(sheet)
		}
	}

	test("a position is a part of a sheet") {
		runTest {
			val server = Server(this, info) { mockk() }
			server.thumbnails.at(0).shouldBeNull()
			runCurrent()
			server.thumbnails.at(0)?.offset shouldBe IntOffset.Zero
			server.thumbnails.at(9_999)?.offset shouldBe IntOffset.Zero
			server.thumbnails.at(230_000)?.offset shouldBe IntOffset(3 * 320, 2 * 180)
			server.thumbnails.at(230_000)?.size shouldBe IntSize(320, 180)
			server.requests shouldContainExactly listOf(0)
		}
	}

	test("positions after the last picture show that one") {
		runTest {
			val server = Server(this, info) { mockk() }
			server.thumbnails.at(99 * sheetLength)
			runCurrent()
			server.requests shouldContainExactly listOf(5)
			server.thumbnails.at(99 * sheetLength)?.offset shouldBe IntOffset(9 * 320, 4 * 180)
		}
	}

	test("a sheet the server does not have is asked for once") {
		runTest {
			val server = Server(this, info) { null }
			repeat(5) {
				server.thumbnails.at(it * 10_000L).shouldBeNull()
				runCurrent()
			}
			server.requests shouldContainExactly listOf(0)
		}
	}

	test("a sheet that loads is asked for once, unless the user has moved on") {
		runTest {
			val server = Server(this, info) { sheet -> if (sheet == 0) awaitCancellation() else mockk<ImageBitmap>().also { delay(100) } }
			repeat(3) {
				server.thumbnails.at(it * 10_000L)
				runCurrent()
			}
			server.requests shouldContainExactly listOf(0)
			server.thumbnails.at(sheetLength)
			advanceTimeBy(101)
			server.thumbnails.at(sheetLength).shouldNotBeNull()
			// It was given up on, not refused.
			server.thumbnails.at(0)
			runCurrent()
			server.requests shouldContainExactly listOf(0, 1, 0)
		}
	}

	test("three sheets stay in memory, those that were used last") {
		runTest {
			val server = Server(this, info) { mockk() }
			fun show(sheet: Int) {
				server.thumbnails.at(sheet * sheetLength)
				runCurrent()
			}
			listOf(0, 1, 2, 0, 3).forEach(::show)
			server.requests shouldContainExactly listOf(0, 1, 2, 3)
			show(0)
			show(1)
			server.requests shouldContainExactly listOf(0, 1, 2, 3, 1)
		}
	}

	test("information that makes no sense shows nothing") {
		runTest {
			Server(this, info.copy(interval = 0)) { mockk() }.thumbnails.at(5_000).shouldBeNull()
			Server(this, info.copy(thumbnailCount = 0)) { mockk() }.thumbnails.at(5_000).shouldBeNull()
		}
	}

	test("the smallest pictures that are wide enough are used") {
		val file = source(1)
		fun widthOf(vararg widths: Int): Int? {
			val sizes = widths.associate { it.toString() to info.copy(width = it) }
			return Thumbnails.infoOf(item(1, BaseItemKind.MOVIE).copy(trickplay = mapOf(file.id!! to sizes)), file)?.width
		}
		widthOf(640, 160, 320) shouldBe 320
		widthOf(160, 200) shouldBe 200
		widthOf().shouldBeNull()
		Thumbnails.infoOf(item(1, BaseItemKind.MOVIE), file).shouldBeNull()
	}
})
