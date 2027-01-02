package app.crackflix.tv.di

import android.net.ConnectivityManager
import android.text.format.DateFormat
import androidx.core.content.getSystemService
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.browse.BrowseCards
import app.crackflix.tv.browse.BrowseSources
import app.crackflix.tv.browse.CategoryViewModel
import app.crackflix.tv.browse.FavoritesViewModel
import app.crackflix.tv.browse.LibraryViewModel
import app.crackflix.tv.browse.ListPreferences
import app.crackflix.tv.browse.ProfileListPreferences
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.home.HomeEnvironment
import app.crackflix.tv.home.HomeViewModel
import app.crackflix.tv.library.CatalogRepository
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.library.ItemChanges
import app.crackflix.tv.library.JellyfinCatalogRepository
import app.crackflix.tv.library.JellyfinLibraryRepository
import app.crackflix.tv.library.LibraryRepository
import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.login.JellyfinServerCheck
import app.crackflix.tv.login.ServerCheck
import app.crackflix.tv.login.SignInViewModel
import app.crackflix.tv.playback.PlaybackStarter
import app.crackflix.tv.profile.HomeScreenRows
import app.crackflix.tv.profile.ProfileRefresh
import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.text.AndroidStrings
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.androidtv.ui.playback.MediaManager
import org.jellyfin.sdk.api.client.HttpClientOptions
import org.jellyfin.sdk.api.okhttp.OkHttpFactory
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.util.Locale

/** Everything Crackflix adds to the original client. */
val crackflixModule = module {
	includes(introModule, itemModule, playerModule, searchModule, settingsModule, updateModule)
	includes(requestsModule, requestSectionModule, requestTitleModule, requestSearchModule, calendarModule)

	single { Deployment.fromBuild() }

	single<Strings> { AndroidStrings(androidContext()) }
	single {
		MediaText(
			strings = get(),
			uses24Hours = { DateFormat.is24HourFormat(androidContext()) },
			dayAndMonth = { DateFormat.getBestDateTimePattern(Locale.getDefault(), "dMMM") },
		)
	}

	single { ItemArt(get()) }
	single { MediaMapper(get(), get(), get()) }
	single<LibraryRepository> { JellyfinLibraryRepository(get(), get(), get(), ProcessLifecycleOwner.get().lifecycle) }
	single<CatalogRepository> { JellyfinCatalogRepository(get()) }
	single { PageLoaderFactory(get(), get()) }
	single { ItemChanges(get(), get()) }
	single { PlaybackStarter(get(), get(), get(), get(), get()) }
	single { ProfileRepository(androidContext(), get(), get(), ProcessLifecycleOwner.get().lifecycleScope) }
	single { ProfileRefresh(get(), get(), get(), get()) }

	single<HomeEnvironment> {
		val settings = get<UserSettingPreferences>()
		val users = get<UserRepository>()
		val media = get<MediaManager>()
		val preferences = get<UserPreferences>()
		object : HomeEnvironment {
			override val sections get() = settings.activeHomesections
			override val nextUpDays get() = preferences[UserPreferences.homeNextUpMaxDays]
			override val user get() = users.currentUser.value
			override val nowPlaying get() = media.currentAudioItem?.takeIf { media.hasAudioQueueItems() }
		}
	}
	single<ListPreferences> { ProfileListPreferences(get()) }
	single { BrowseCards(get(), get(), get(), get(), get()) }
	single { BrowseSources(get(), get(), get(), get(), get(), get(), get(), get()) }

	single<ServerCheck> { JellyfinServerCheck(get(), get<OkHttpFactory>().createClient(get<HttpClientOptions>())) }
	single { HomeScreenRows(androidContext(), get(), ProcessLifecycleOwner.get().lifecycleScope) }
	viewModel { parameters ->
		val preferences = get<AuthenticationPreferences>()
		val requests = get<RequestServer>()
		val homeScreen = get<HomeScreenRows>()
		SignInViewModel(
			serverId = parameters.getOrNull(),
			servers = get(),
			users = get(),
			authentication = get(),
			check = get(),
			deployment = get(),
			strings = get(),
			sortBy = { preferences[AuthenticationPreferences.sortBy] },
			onRemove = { server, user ->
				requests.forget(server, user)
				if (preferences[AuthenticationPreferences.lastUserId] == user.toString()) homeScreen.clear()
			},
			isOnline = { androidContext().getSystemService<ConnectivityManager>()?.activeNetwork != null },
		)
	}

	viewModel { HomeViewModel(get(), get(), get(), get(), get(), get()) }
	viewModel { parameters -> LibraryViewModel(parameters.get(), parameters.getOrNull(), get(), get(), get(), get()) }
	viewModel { parameters -> CategoryViewModel(parameters.get(), get(), get(), get(), get()) }
	viewModel { FavoritesViewModel(get(), get(), get(), get()) }
}
