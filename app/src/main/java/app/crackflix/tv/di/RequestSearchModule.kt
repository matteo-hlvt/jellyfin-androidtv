package app.crackflix.tv.di

import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.requests.search.LibraryCopies
import app.crackflix.tv.requests.search.QuietRequestAccess
import app.crackflix.tv.requests.search.RequestResults
import app.crackflix.tv.requests.search.RequestSearch
import app.crackflix.tv.requests.search.SeerrSearchViewModel
import app.crackflix.tv.search.SearchAnswer
import app.crackflix.tv.search.SearchViewModel
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val requestSearchModule = module {
	single { RequestResults(get(), get()) }
	single { LibraryCopies(get()) }
	single { QuietRequestAccess(get(), ProcessLifecycleOwner.get().lifecycleScope) }
	viewModel { parameters ->
		val server = get<RequestServer>()
		SeerrSearchViewModel(
			search = SearchViewModel(
				query = parameters.get(),
				sources = listOf(RequestSearch(server, get(), get(), get())),
				suggestions = { SearchAnswer() },
				recent = get(),
				strings = get(),
				loaders = get(),
				changes = server.changes,
			),
			server = server,
			strings = get(),
		)
	}
}
