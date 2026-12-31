package app.crackflix.tv.seerr

/** Compares a draft with the details of its title: they list every request for it, whatever its status or age. */
internal class RequestLookup(private val details: Details) {
	/** @return The request of the verified account that covers [draft], or null if it does not exist. */
	suspend fun find(login: Login, draft: RequestDraft): SeerrResult<SeerrRequest?> {
		return when (draft.key.type) {
			MediaType.MOVIE -> when (val movie = details.movie(login, draft.key.tmdbId)) {
				is SeerrResult.Failure -> movie
				is SeerrResult.Success -> SeerrResult.Success(movie.value.library.active(draft).firstOrNull())
			}

			MediaType.SERIES -> when (val series = details.series(login, draft.key.tmdbId)) {
				is SeerrResult.Failure -> series
				is SeerrResult.Success -> SeerrResult.Success(covering(series.value, draft))
			}
		}
	}

	/** Which seasons would have to be in [draft] too if the series can only be requested as a whole. Specials do not count. */
	suspend fun leftOut(login: Login, draft: RequestDraft): SeerrResult<Set<Int>> =
		when (val series = details.series(login, draft.key.tmdbId)) {
			is SeerrResult.Failure -> series
			is SeerrResult.Success -> SeerrResult.Success(
				series.value.requestableSeasons(draft.is4k).map { it.number }.filter { it != 0 && it !in draft.seasons }.toSet()
			)
		}

	/**
	 * Seerr quietly leaves out seasons that need no request. So the draft went through exactly if none of its seasons is left to
	 * request and one of the account's own requests has a part in that.
	 */
	private fun covering(series: SeriesDetails, draft: RequestDraft): SeerrRequest? {
		val open = series.requestableSeasons(draft.is4k).filter { it.number in draft.seasons }
		// Specials that are switched off in Seerr stay open for good and prove nothing.
		if (open.any { it.number != 0 }) return null
		return series.library.active(draft).firstOrNull { request -> request.seasons.any { it.number in draft.seasons } }
	}

	private fun LibraryState.active(draft: RequestDraft) = ownRequests.filter { request ->
		request.is4k == draft.is4k && request.status != RequestStatus.DECLINED && request.status != RequestStatus.COMPLETED
	}
}
