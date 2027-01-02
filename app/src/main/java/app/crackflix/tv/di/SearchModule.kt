package app.crackflix.tv.di

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.requests.search.RequestSearch
import app.crackflix.tv.search.LibrarySearch
import app.crackflix.tv.search.ProfileRecentSearches
import app.crackflix.tv.search.RecentSearches
import app.crackflix.tv.search.SearchViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val searchModule = module {
	single { LibrarySearch(get(), get(), get(), get(), get()) }
	single<RecentSearches> { ProfileRecentSearches(get()) }
	viewModel { parameters ->
		val library = get<LibrarySearch>()
		val server = get<RequestServer>()
		SearchViewModel(
			query = parameters.get(),
			sources = listOf(library, RequestSearch(server, get(), get(), get(), get<QuietRequestAccess>())),
			suggestions = library,
			recent = get(),
			strings = get(),
			loaders = get(),
			changes = server.changes,
		)
	}
}
