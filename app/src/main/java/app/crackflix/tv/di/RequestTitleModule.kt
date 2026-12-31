package app.crackflix.tv.di

import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.navigation.Route
import app.crackflix.tv.requests.title.OutcomeText
import app.crackflix.tv.requests.title.PlayableTitles
import app.crackflix.tv.requests.title.RequestMenuMapper
import app.crackflix.tv.requests.title.RequestMessages
import app.crackflix.tv.requests.title.RequestProgressMapper
import app.crackflix.tv.requests.title.RequestSender
import app.crackflix.tv.requests.title.RequestText
import app.crackflix.tv.requests.title.SeerrTitleViewModel
import app.crackflix.tv.requests.title.ServiceOptionsMapper
import app.crackflix.tv.requests.title.TitlePageMapper
import app.crackflix.tv.requests.title.hasTrailer
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

/** The page of a title on the request server, and the requests that are made there. */
val requestTitleModule = module {
	single { RequestText(get(), get()) }
	single { ServiceOptionsMapper(get(), get()) }
	single { RequestMenuMapper(get(), get(), get(), get(), get()) }
	single { RequestProgressMapper(get(), get(), get()) }
	single { TitlePageMapper(get(), get(), get(), get(), get(), get()) }
	single { RequestMessages(get()) }
	single { OutcomeText(get(), get()) }
	single { RequestSender(get(), get(), get(), ProcessLifecycleOwner.get().lifecycleScope) }
	factory { PlayableTitles(get(), get(), get(), get(), get()) }
	viewModel { (route: Route.SeerrTitle) ->
		val users = get<UserRepository>()
		SeerrTitleViewModel(
			route = route,
			server = get(),
			sender = get(),
			messages = get(),
			pages = get(),
			menus = get(),
			progress = get(),
			library = get(),
			loaders = get(),
			strings = get(),
			profileName = { users.currentUser.value?.name.orEmpty() },
			hasTrailer = { hasTrailer(androidContext(), it) },
		)
	}
}
