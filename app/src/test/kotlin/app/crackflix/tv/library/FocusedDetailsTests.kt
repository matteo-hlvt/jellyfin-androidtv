package app.crackflix.tv.library

import app.crackflix.tv.ui.model.Reflection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest
import org.jellyfin.sdk.api.client.exception.TimeoutException
import kotlin.time.Duration.Companion.seconds

@OptIn(ExperimentalCoroutinesApi::class)
class FocusedDetailsTests : FunSpec({
	fun reflection(id: String, overview: String? = null) = Reflection(id, "Title $id", overview = overview)

	test("loads only what focus rests on") {
		runTest {
			val loaded = mutableListOf<String>()
			val focused = FocusedDetails(backgroundScope) { id ->
				loaded += id
				emit(reflection(id))
			}
			listOf("a", "b", "c").forEach(focused::onFocus)
			advanceTimeBy(1.seconds)
			loaded shouldContainExactly listOf("c")
			focused.details.value?.id shouldBe "c"

			focused.onFocus("a")
			focused.details.value shouldBe null
			advanceTimeBy(1.seconds)
			focused.onFocus("c")
			focused.details.value?.id shouldBe "c"
			loaded shouldContainExactly listOf("c", "a")
		}
	}

	test("shows what it knows before the rest arrives") {
		runTest {
			var loads = 0
			val focused = FocusedDetails(backgroundScope) { id ->
				loads++
				emit(reflection(id, "first"))
				delay(5.seconds)
				emit(reflection(id, "complete"))
			}
			focused.onFocus("a")
			advanceTimeBy(1.seconds)
			focused.details.value?.overview shouldBe "first"

			// Whoever leaves too early has to wait for the rest again.
			focused.onFocus("b")
			focused.onFocus("a")
			focused.details.value shouldBe null
			advanceTimeBy(6.seconds)
			focused.details.value?.overview shouldBe "complete"
			loads shouldBe 2

			focused.onFocus("b")
			focused.onFocus("a")
			focused.details.value?.overview shouldBe "complete"
			loads shouldBe 2
		}
	}

	test("a failed or empty refresh leaves what is shown") {
		runTest {
			var answer: () -> Reflection? = { reflection("a") }
			val focused = FocusedDetails(backgroundScope) { answer()?.let { emit(it) } }
			focused.onFocus("a")
			advanceTimeBy(1.seconds)

			answer = { throw TimeoutException() }
			focused.refresh()
			advanceTimeBy(1.seconds)
			focused.details.value?.id shouldBe "a"
			answer = { null }
			focused.refresh()
			advanceTimeBy(1.seconds)
			focused.details.value?.id shouldBe "a"

			answer = { reflection("a", "new") }
			focused.refresh()
			advanceTimeBy(1.seconds)
			focused.details.value?.overview shouldBe "new"
		}
	}
})
