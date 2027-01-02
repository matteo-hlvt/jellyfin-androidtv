package app.crackflix.tv.di

import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.section.ConnectedProfiles
import app.crackflix.tv.requests.section.ProfileFacts
import app.crackflix.tv.requests.section.SectionAccess
import app.crackflix.tv.requests.section.SectionLists
import app.crackflix.tv.requests.section.SeerrPersonMapper
import app.crackflix.tv.requests.section.SeerrPersonViewModel
import app.crackflix.tv.requests.section.SeerrViewModel
import app.crackflix.tv.requests.section.SignedInProfileFacts
import app.crackflix.tv.ui.seerr.browse.SeerrTab
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.time.Clock

val requestSectionModule = module {
	single { ConnectedProfiles() }
	single<ProfileFacts> { SignedInProfileFacts(get(), get(), get<ProfileRepository>().badge) }
	single { SectionLists(get(), get(), get(), get()) }
	single { SeerrPersonMapper(get(), get(), get(), get()) }

	viewModel { parameters ->
		val server = get<RequestServer>()
		SeerrViewModel(
			first = parameters.getOrNull() ?: SeerrTab.Discover,
			server = server,
			preferences = get(),
			strings = get(),
			clock = Clock.systemDefaultZone(),
			listOf = get<SectionLists>()::of,
		) { scope, onLogin ->
			SectionAccess(server.client, scope, ProcessLifecycleOwner.get().lifecycleScope, get(), get(), get(), onLogin)
		}
	}
	viewModel { parameters -> SeerrPersonViewModel(parameters.get(), get(), get(), get(), get(), Clock.systemDefaultZone()) }
}
