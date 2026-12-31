package app.crackflix.tv.item

import app.crackflix.tv.ui.detail.CollectionDetailState
import app.crackflix.tv.ui.detail.DetailLayout
import app.crackflix.tv.ui.detail.DetailProblem
import app.crackflix.tv.ui.detail.EpisodeDetailState
import app.crackflix.tv.ui.detail.MovieDetailState
import app.crackflix.tv.ui.detail.PersonDetailState
import app.crackflix.tv.ui.detail.SeriesDetailState
import org.jellyfin.sdk.model.api.BaseItemKind

/** The page that fits an item, or what stands in for it. */
sealed interface ItemPage {
	data class Loading(val layout: DetailLayout, val breadcrumb: List<String>) : ItemPage
	data class Problem(val problem: DetailProblem, val breadcrumb: List<String>) : ItemPage
	data class Movie(val state: MovieDetailState) : ItemPage
	data class Series(val state: SeriesDetailState) : ItemPage
	data class Episode(val state: EpisodeDetailState) : ItemPage
	data class Person(val state: PersonDetailState) : ItemPage
	data class Collection(val state: CollectionDetailState) : ItemPage

	companion object {
		/** The kinds of items there is a page for. A season is shown as part of its series. */
		val Kinds = setOf(
			BaseItemKind.MOVIE,
			BaseItemKind.SERIES,
			BaseItemKind.SEASON,
			BaseItemKind.EPISODE,
			BaseItemKind.PERSON,
			BaseItemKind.BOX_SET,
		)
	}
}
