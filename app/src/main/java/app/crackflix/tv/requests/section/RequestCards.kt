package app.crackflix.tv.requests.section

import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.requests.shown
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.seerr.TitledRequest
import app.crackflix.tv.seerr.total
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.model.Reflection
import app.crackflix.tv.ui.seerr.browse.RequestDetail
import org.jellyfin.androidtv.R
import kotlin.math.floor

/** Turns requests into cards. One title can have several, so a card has the number of its request. */
internal class RequestCards(private val mapper: RequestMapper, private val text: MediaText, private val strings: Strings) {
	fun card(entry: TitledRequest): MediaCard {
		val request = entry.request
		val title = entry.summary?.title ?: strings[R.string.crackflix_requests_unknown_title]
		val art = mapper.poster(title, entry.summary?.posterPath)
		return MediaCard(
			id = entry.cardId,
			title = title,
			meta = entry.summary?.year?.toString(),
			art = art,
			type = request.title?.type?.shown,
			status = request.displayStatus.shown,
			reflection = Reflection(
				id = entry.cardId,
				title = title,
				facts = listOfNotNull(entry.summary?.year?.toString(), progressOf(request)),
				chips = listOf(MetaChip.Status(request.displayStatus.shown)),
				art = art,
			),
		)
	}

	/** The [details] of its title, with how far this request for it got. */
	fun describe(details: Reflection, entry: TitledRequest) = details.copy(
		id = entry.cardId,
		facts = details.facts + listOfNotNull(progressOf(entry.request)),
		chips = details.chips.filterNot { it is MetaChip.Status } + MetaChip.Status(entry.request.displayStatus.shown),
	)

	fun detail(entry: TitledRequest) = RequestDetail(
		requestedOn = entry.request.requestedAt?.let { text.shortDate(it) },
		seasons = entry.request.seasons.map { it.number },
	)

	/** "42% downloaded", rounded down as on the page of the title. Null while nothing is being downloaded. */
	private fun progressOf(request: SeerrRequest): String? {
		if (request.displayStatus != DisplayStatus.DOWNLOADING) return null
		val progress = request.downloads.total()?.progress ?: return null
		return strings[R.string.crackflix_requests_downloaded, text.percent(floor(progress.toFloat() * Percent))]
	}

	private companion object {
		const val Percent = 100
	}
}

internal val TitledRequest.cardId get() = request.id.toString()
