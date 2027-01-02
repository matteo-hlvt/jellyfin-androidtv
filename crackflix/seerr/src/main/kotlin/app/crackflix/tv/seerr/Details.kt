package app.crackflix.tv.seerr

import app.crackflix.tv.seerr.http.ApiCall
import app.crackflix.tv.seerr.http.Method
import app.crackflix.tv.seerr.parse.DetailsParser

/** The two reads that both the catalog and the lookup need. */
internal class Details(private val calls: Calls, private val language: () -> String?, private val country: () -> String?) {
	suspend fun movie(login: Login, tmdbId: Int): SeerrResult<MovieDetails> =
		calls.read(login, call(TitleKey(MediaType.MOVIE, tmdbId))) { ok, account ->
			ok.node?.let { DetailsParser(account.id, country()).movie(it) }
		}

	suspend fun series(login: Login, tmdbId: Int): SeerrResult<SeriesDetails> =
		calls.read(login, call(TitleKey(MediaType.SERIES, tmdbId))) { ok, account ->
			ok.node?.let { DetailsParser(account.id, country()).series(it) }
		}

	private fun call(key: TitleKey) = ApiCall(Method.GET, key.path, listOfNotNull(language()?.let { "language" to it }))
}
