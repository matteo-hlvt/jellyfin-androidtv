package app.crackflix.tv.di

import app.crackflix.tv.item.Discovery
import app.crackflix.tv.item.ItemPageMapper
import app.crackflix.tv.item.ItemPageRepository
import app.crackflix.tv.item.ItemPartsMapper
import app.crackflix.tv.item.ItemText
import app.crackflix.tv.item.ItemViewModel
import app.crackflix.tv.item.JellyfinItemPageRepository
import app.crackflix.tv.item.PersonPageMapper
import app.crackflix.tv.item.SeriesPageMapper
import app.crackflix.tv.item.VersionMapper
import app.crackflix.tv.navigation.Route
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.util.profile.createDeviceProfile
import org.jellyfin.androidtv.util.sdk.TrailerUtils
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** The detail pages. */
val itemModule = module {
	single { ItemText(get(), get()) }
	single { VersionMapper(get(), get()) }
	single { ItemPartsMapper(get(), get(), get(), get(), get()) }
	single { SeriesPageMapper(get(), get(), get(), get(), get(), get()) }
	factory { PersonPageMapper(get(), get(), get(), get(), get(), get(), get()) }
	factory { ItemPageMapper(get(), get(), get(), get(), get(), get(), get(), get(), get()) }
	single<ItemPageRepository> {
		val users = get<UserRepository>()
		JellyfinItemPageRepository(
			api = get(),
			dataRefreshService = get(),
			user = { users.currentUser.value },
			deviceProfile = { createDeviceProfile(androidContext(), get(), get()) },
		)
	}
	single { Discovery(get(), get(), get()) }
	viewModel { (route: Route.Item) ->
		val sessions = get<SessionRepository>()
		ItemViewModel(
			route = route,
			library = get(),
			repository = get(),
			changes = get(),
			dataRefreshService = get(),
			strings = get(),
			pages = get(),
			loaders = get(),
			discovery = get(),
			hasExternalTrailer = { TrailerUtils.getExternalTrailerIntent(androidContext(), it) != null },
			profile = { sessions.currentSession.value?.userId },
		)
	}
}
