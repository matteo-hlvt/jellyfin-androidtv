package app.crackflix.tv.app

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.content.pm.ProviderInfo
import android.net.Uri
import androidx.tvprovider.media.tv.TvContractCompat
import app.crackflix.tv.login.SignInViewModel
import app.crackflix.tv.settings.SettingsViewModel
import kotlinx.coroutines.runBlocking
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.sdk.model.api.UserDto
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.koin.core.context.GlobalContext
import org.koin.core.parameter.parametersOf
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.util.concurrent.CopyOnWriteArrayList

/** What the home screen of the TV still shows of a profile that left. */
class HomeScreenRowsTest : AppTest() {
	/** The rows of all apps on the home screen. It remembers what was taken off. */
	private class HomeScreen : ContentProvider() {
		val cleared = CopyOnWriteArrayList<Uri>()

		override fun onCreate() = true
		override fun delete(uri: Uri, selection: String?, arguments: Array<String>?) = 0.also { cleared += uri }
		override fun getType(uri: Uri) = null
		override fun insert(uri: Uri, values: ContentValues?) = null
		override fun update(uri: Uri, values: ContentValues?, selection: String?, arguments: Array<String>?) = 0
		override fun query(uri: Uri, columns: Array<String>?, selection: String?, arguments: Array<String>?, order: String?) = null
	}

	private lateinit var homeScreen: HomeScreen

	@Before
	fun showHomeScreen() {
		val info = ProviderInfo().apply {
			authority = TvContractCompat.AUTHORITY
			name = HomeScreen::class.java.name
			packageName = "com.android.providers.tv"
		}
		shadowOf(application.packageManager).run {
			setSystemFeature(PackageManager.FEATURE_LEANBACK, true)
			addOrUpdateProvider(info)
		}
		homeScreen = Robolectric.buildContentProvider(HomeScreen::class.java).create(info).get()
	}

	private fun assertCleared() {
		val expected = setOf(TvContractCompat.PreviewPrograms.CONTENT_URI, TvContractCompat.WatchNextPrograms.CONTENT_URI)
		val end = System.currentTimeMillis() + 5_000
		while (!homeScreen.cleared.containsAll(expected) && System.currentTimeMillis() < end) Thread.sleep(20)
		assertEquals(expected, homeScreen.cleared.toSet())
	}

	private fun remove(user: UserDto) {
		val page = GlobalContext.get().get<SignInViewModel> { parametersOf(jellyfin.serverId) }
		page.remove(page.state.value.profiles.single { it.id == user.id.toString() })
	}

	@Test
	fun signingOutTakesTheRowsAway() {
		store(jellyfin.userA)
		signIn(jellyfin.userA)
		koin<SettingsViewModel>().signOut()
		assertCleared()
	}

	@Test
	fun removingTheProfileThatWasUsedLastTakesTheRowsAway() {
		store(jellyfin.userA)
		store(jellyfin.userB)
		koin<AuthenticationPreferences>()[AuthenticationPreferences.lastUserId] = jellyfin.userA.id.toString()
		runBlocking { koin<ServerRepository>().loadStoredServers() }
		remove(jellyfin.userB)
		Thread.sleep(500)
		assertEquals("They belong to the other profile", emptyList<Uri>(), homeScreen.cleared)
		remove(jellyfin.userA)
		assertCleared()
	}
}
