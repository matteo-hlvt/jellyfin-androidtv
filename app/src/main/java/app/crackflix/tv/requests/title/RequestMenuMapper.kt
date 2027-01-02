package app.crackflix.tv.requests.title

import app.crackflix.tv.requests.RequestMapper
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.SeasonSummary
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.seerr.detail.RequestMenu
import app.crackflix.tv.ui.seerr.detail.RequestSeason
import app.crackflix.tv.ui.seerr.detail.RequestTerms
import app.crackflix.tv.ui.seerr.detail.SeasonChoice
import app.crackflix.tv.ui.seerr.detail.SeasonStatus
import org.jellyfin.androidtv.R

/** Decides what a profile can request of a title, and says why when that is nothing. */
internal class RequestMenuMapper(
	private val mapper: RequestMapper,
	private val options: ServiceOptionsMapper,
	private val text: MediaText,
	private val words: RequestText,
	private val strings: Strings,
) {
	/** Null when there is nothing this profile could ask for. */
	fun menu(data: TitleData): RequestMenu? {
		val details = data.details ?: return null
		val viewer = data.asking ?: data.viewer ?: return null
		if (blockedReason(data) != null || !hasSomethingLeft(data)) return null
		return RequestMenu(
			facts = facts(details),
			profile = nameOf(viewer),
			quality = options.quality(data.services),
			rootFolder = options.rootFolder(data.services),
			server = options.server(data.services),
			terms = terms(data, viewer),
			seasons = if (details is TitleDetails.Series) seasons(data) else null,
		)
	}

	/** Why this profile cannot request the title, unless its status says it already. */
	fun blockedReason(data: TitleData): String? {
		val library = data.library ?: return null
		val viewer = data.viewer ?: return null
		val type = data.key.type
		return when {
			library.blocklisted -> strings[R.string.crackflix_request_title_blocklisted].takeIf { data.playable == null }
			// Seerr does not take another request while the failed one exists.
			data.status == DisplayStatus.FAILED && !hasSomethingLeft(data) -> strings[R.string.crackflix_request_title_failed_before]
			data.details is TitleDetails.Series && data.status == DisplayStatus.NOT_IN_LIBRARY && !hasSomethingLeft(data) ->
				strings[R.string.crackflix_request_title_no_seasons]

			!hasSomethingLeft(data) -> null
			!viewer.account.permissions.mayRequest(type, is4k = false) ->
				strings[if (type == MediaType.MOVIE) R.string.crackflix_request_title_no_movies else R.string.crackflix_request_title_no_shows]

			data.quota?.allows(1) == false -> words.usedUp(data.quota, type)
			else -> null
		}
	}

	/** The seasons that can be asked for, in the order of the menu. */
	fun requestable(data: TitleData): List<SeasonSummary> {
		val open = (data.details as? TitleDetails.Series)?.series?.copy(seasons = data.seasons)?.requestableSeasons().orEmpty()
		return seasonsOf(data).filter { it in open }
	}

	private fun hasSomethingLeft(data: TitleData): Boolean = when (data.details) {
		null -> false
		is TitleDetails.Movie -> data.status.isRequestable
		is TitleDetails.Series -> data.status != DisplayStatus.UNKNOWN && requestable(data).isNotEmpty()
	}

	/** Specials come last, and only if the server takes requests for them. */
	private fun seasonsOf(data: TitleData): List<SeasonSummary> {
		val (specials, seasons) = data.seasons.partition { it.number == 0 }
		return seasons.sortedBy { it.number } + specials.filter { data.settings?.specialsEnabled == true || !it.status.isRequestable }
	}

	/** Year, length and genres. The menu has no room for the rest. */
	private fun facts(details: TitleDetails): List<String> = when (details) {
		is TitleDetails.Movie -> mapper.facts(details.movie) - setOfNotNull(details.movie.certification?.rating)
		is TitleDetails.Series -> mapper.facts(details.series) - setOfNotNull(details.series.certification?.rating)
	}

	private fun nameOf(viewer: Viewer): String {
		val account = viewer.account.displayName
		val isSame = viewer.profileName.trim().equals(account.trim(), ignoreCase = true)
		return if (isSame) viewer.profileName else strings[R.string.crackflix_request_title_account, viewer.profileName, account]
	}

	private fun terms(data: TitleData, viewer: Viewer): RequestTerms {
		val left = data.quota?.let { words.left(it, data.key.type) }
		return when {
			left != null -> RequestTerms.Quota(left)
			viewer.account.permissions.isAutoApproved(data.key.type, is4k = false) -> RequestTerms.AutoApproved
			else -> RequestTerms.NeedsApproval
		}
	}

	private fun seasons(data: TitleData): SeasonChoice {
		val open = requestable(data)
		val limit = data.quota?.remaining
		return SeasonChoice(
			seasons = seasonsOf(data).map { season ->
				RequestSeason(
					id = season.number.toString(),
					label = labelOf(season),
					status = statusOf(season),
					isRequestable = season in open,
					episodeCount = season.episodeCount?.takeIf { it > 0 },
				)
			},
			preselected = preselected(data.seasons, open, limit).mapTo(LinkedHashSet()) { it.number.toString() },
			allowsPartial = data.settings?.partialRequestsEnabled != false,
			limit = limit,
		)
	}

	/**
	 * All seasons that are missing when those are few. Otherwise the one that comes next: after the last season that is there or on its
	 * way, or the first. Seasons that have not started and specials are left for the person to pick.
	 */
	private fun preselected(seasons: List<SeasonSummary>, requestable: List<SeasonSummary>, limit: Int?): List<SeasonSummary> {
		val missing = requestable.filter { it.number > 0 && !it.isUpcoming }
		val picked = if (missing.size <= FewSeasons) {
			missing
		} else {
			val last = seasons.filter { it.number > 0 && !it.status.isRequestable }.maxOfOrNull { it.number } ?: 0
			listOf(missing.firstOrNull { it.number > last } ?: missing.first())
		}
		return picked.take(limit ?: picked.size)
	}

	private fun labelOf(season: SeasonSummary): String = when (season.number) {
		0 -> strings[R.string.crackflix_request_title_specials]
		else -> strings[R.string.crackflix_request_title_season, season.number]
	}

	private fun statusOf(season: SeasonSummary): SeasonStatus = when (season.status) {
		DisplayStatus.AVAILABLE -> SeasonStatus.InLibrary
		DisplayStatus.PARTIALLY_AVAILABLE -> SeasonStatus.Partial
		DisplayStatus.REQUESTED, DisplayStatus.APPROVED -> SeasonStatus.Requested
		DisplayStatus.DOWNLOADING -> SeasonStatus.Downloading
		DisplayStatus.FAILED -> SeasonStatus.Failed
		DisplayStatus.UNKNOWN -> SeasonStatus.Unknown
		DisplayStatus.NOT_IN_LIBRARY, DisplayStatus.DECLINED ->
			season.airDate?.takeIf { season.isUpcoming }?.let { SeasonStatus.Airs(text.shortDate(it)) } ?: SeasonStatus.NotRequested
	}

	private val SeasonSummary.isUpcoming: Boolean get() = airDate?.isAfter(words.today) == true

	private companion object {
		const val FewSeasons = 3
	}
}
