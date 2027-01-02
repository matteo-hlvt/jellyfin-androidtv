package app.crackflix.tv.app

import app.crackflix.tv.profile.ProfileRepository
import coil3.ImageLoader
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationStore
import org.jellyfin.androidtv.ui.startup.StartupActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Test

class ProfilePictureTest : AppTest() {
	private val user get() = jellyfin.userA
	private val picture get() = koin<ProfileRepository>().badge.value.picture?.url
	private val remembered get() = koin<AuthenticationStore>().getUser(jellyfin.serverId, user.id)!!.imageTag
	private val questions get() = jellyfin.requests.count { it == "GET /Users/Me" }

	@Test
	fun aPictureThatWasSetElsewhereAppearsWhenSomebodyComesBack() {
		openApp()
		waitForText("Recently added Movies")
		assertNull(picture)
		capture("app-picture-before")

		jellyfin.pictures[user.id] = "first"
		leaveAndReturn()
		waitFor("the picture") { picture?.contains("first") == true }
		waitFor("the TV to remember it") { remembered == "first" }
		waitFor("the download") { jellyfin.pictureRequests.any { "first" in it } }
		capture("app-picture-after")

		jellyfin.pictures[user.id] = "second"
		leaveAndReturn()
		waitFor("the other picture") { picture?.contains("second") == true }
		waitFor("the TV to remember the other one") { remembered == "second" }

		jellyfin.pictures.remove(user.id)
		leaveAndReturn()
		waitFor("no picture") { picture == null }
		waitFor("the TV to forget it") { remembered == null }
	}

	@Test
	fun theProfilePickerShowsThePictureToo() {
		openApp()
		waitForText("Recently added Movies")
		jellyfin.pictures[user.id] = "first"
		leaveAndReturn()
		waitFor("the TV to remember it") { remembered == "first" }

		waitFor("the download for the rail") { jellyfin.pictureRequests.any { "first" in it } }
		// Otherwise it has the picture already.
		koin<ImageLoader>().run {
			memoryCache?.clear()
			diskCache?.clear()
		}
		jellyfin.pictureRequests.clear()
		koin<SessionRepository>().destroyCurrentSession()
		launch<StartupActivity>()
		waitForText("Anna")
		waitFor("the download") { jellyfin.pictureRequests.any { "first" in it } }
		capture("app-picture-profiles")
	}

	@Test
	fun nothingChangesWhenTheServerIsGoneOrHasNoNews() {
		jellyfin.pictures[user.id] = "first"
		openApp()
		waitForText("Recently added Movies")
		waitFor("the TV to remember it") { remembered == "first" }
		val before = koin<UserRepository>().currentUser.value

		val asked = questions
		leaveAndReturn()
		waitFor("the question") { questions > asked }
		settle()
		assertSame("the same user, so no page loads again", before, koin<UserRepository>().currentUser.value)

		jellyfin.isOffline = true
		leaveAndReturn()
		settle()
		assertNotNull(picture)
		assertEquals("first", remembered)
		assertSame(before, koin<UserRepository>().currentUser.value)
	}
}
