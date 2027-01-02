package app.crackflix.tv.requests.section

import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeerrCatalog
import app.crackflix.tv.seerr.TitleKey
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.ui.model.Reflection
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/** What the pill says about a title once somebody looks at it for a moment. */
internal class PillDetails(private val catalog: SeerrCatalog, private val mapper: RequestMapper) {
	/** Emits the details, and again with the ratings of other sites, for which the server takes seconds. Nothing when there are none. */
	fun of(title: TitleKey): Flow<Reflection> = when (title.type) {
		MediaType.MOVIE -> flow {
			val movie = catalog.movie(title.tmdbId).getOrNull() ?: return@flow
			emit(mapper.pill(movie))
			catalog.ratings(title).getOrNull()?.let { emit(mapper.pill(movie, it)) }
		}

		MediaType.SERIES -> flow {
			val series = catalog.series(title.tmdbId).getOrNull() ?: return@flow
			emit(mapper.pill(series))
			catalog.ratings(title).getOrNull()?.let { emit(mapper.pill(series, it)) }
		}
	}
}
