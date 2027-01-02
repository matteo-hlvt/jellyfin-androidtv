package app.crackflix.tv.app

import android.content.Context
import android.view.View
import app.crackflix.tv.intro.IntroVideo
import kotlinx.coroutines.CompletableDeferred

/** Takes the place of the video of the intro, which cannot play here. A test says how far it is. */
class FakeIntroVideo(context: Context) : IntroVideo {
	override val view = View(context)
	private val picture = CompletableDeferred<Boolean>()
	private val end = CompletableDeferred<Unit>()

	/** Whether it can be seen and heard. */
	var hasBegun = false
		private set

	var isReleased = false
		private set

	fun showPicture() = picture.complete(true)

	fun fail() = picture.complete(false)

	fun finish() = end.complete(Unit)

	override suspend fun awaitPicture() = picture.await()

	override suspend fun begin() {
		check(!isReleased)
		hasBegun = true
	}

	override suspend fun awaitEnd() = end.await()

	override fun release() {
		check(!isReleased) { "Released twice" }
		isReleased = true
	}
}
