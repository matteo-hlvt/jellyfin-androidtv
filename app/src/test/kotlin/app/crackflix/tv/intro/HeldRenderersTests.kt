package app.crackflix.tv.intro

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.RenderersFactory
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

@OptIn(UnstableApi::class)
class HeldRenderersTests : FunSpec({
	fun renderer(type: Int) = mockk<Renderer>(relaxed = true) {
		every { trackType } returns type
		every { isReady } returns true
	}

	fun hold(vararg renderers: Renderer, isHeld: () -> Boolean) =
		HeldRenderersFactory(RenderersFactory { _, _, _, _, _ -> arrayOf(*renderers) }, isHeld)
			.createRenderers(mockk(), mockk(), mockk(), mockk(), mockk())

	test("picture and sound do nothing until they are let go") {
		for (type in listOf(C.TRACK_TYPE_VIDEO, C.TRACK_TYPE_AUDIO)) {
			var isHeld = true
			val renderer = renderer(type)
			val (held) = hold(renderer) { isHeld }

			held.render(10, 20)
			held.isReady shouldBe false
			verify(exactly = 0) { renderer.render(any(), any()) }

			isHeld = false
			held.render(30, 40)
			held.isReady shouldBe true
			verify(exactly = 1) { renderer.render(30, 40) }
		}
	}

	test("everything else passes") {
		val renderer = renderer(C.TRACK_TYPE_VIDEO)
		val (held) = hold(renderer) { true }
		held.start()
		held.trackType shouldBe C.TRACK_TYPE_VIDEO
		verify { renderer.start() }

		// Subtitles need neither a decoder nor the sound output.
		val text = renderer(C.TRACK_TYPE_TEXT)
		hold(text) { true }.single() shouldBeSameInstanceAs text
	}
})
