package app.crackflix.tv.requests.title

import app.crackflix.tv.item.ItemText
import app.crackflix.tv.requests.shown
import app.crackflix.tv.seerr.DisplayStatus
import app.crackflix.tv.seerr.DownloadProgress
import app.crackflix.tv.seerr.RequestStatus
import app.crackflix.tv.seerr.SeasonSummary
import app.crackflix.tv.seerr.SeerrRequest
import app.crackflix.tv.seerr.total
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.seerr.detail.RequestInfo
import app.crackflix.tv.ui.seerr.detail.RequestStep
import app.crackflix.tv.ui.seerr.detail.RequestStep.Progress
import app.crackflix.tv.ui.seerr.detail.RequestStep.Stage

/** Tells how far the request for a title has come. */
internal class RequestProgressMapper(private val text: MediaText, private val itemText: ItemText, private val words: RequestText) {
	/** The own request the page is about, or what is known about one of somebody else. Null when there is none that still matters. */
	fun request(data: TitleData): RequestInfo? {
		val library = data.library ?: return null
		val own = own(data)
		if (own != null) return own(own, data)
		val seasons = data.seasons.filter { it.status.isUnderway || it.status == DisplayStatus.FAILED }
		val status = when {
			data.status.isUnderway || data.status == DisplayStatus.FAILED -> data.status
			// A series that is there in part can still have seasons on their way.
			data.status == DisplayStatus.PARTIALLY_AVAILABLE && library.requestedByOthers -> seasons.map { it.status }.maxOrNull()
			else -> null
		} ?: return null
		return RequestInfo(
			steps = steps(status, library.downloads),
			seasons = seasonsOf(seasons.map(SeasonSummary::number)),
			status = status.shown,
		)
	}

	/** The own request the page was opened for, else the newest one that still says something about the title. */
	fun own(data: TitleData): SeerrRequest? {
		val own = data.library?.ownRequests.orEmpty().filter { request ->
			!request.is4k && when (request.status) {
				// Somebody else has asked since, or it came by another way.
				RequestStatus.DECLINED -> request.id == data.request || !data.status.isUnderway && data.status != DisplayStatus.AVAILABLE
				// The files can be gone again.
				RequestStatus.COMPLETED -> data.status.isInLibrary
				else -> true
			}
		}
		return own.firstOrNull { it.id == data.request } ?: own.firstOrNull()
	}

	private fun own(request: SeerrRequest, data: TitleData): RequestInfo {
		// [own] made sure that the files are there, also when the server has not noticed yet.
		val status = if (request.status == RequestStatus.COMPLETED) DisplayStatus.AVAILABLE else request.displayStatus
		return RequestInfo(
			steps = steps(
				status,
				request.downloads,
				requested = request.requestedAt?.let(words::ago),
				answered = request.changedAt?.let(words::ago),
				available = data.library?.addedAt?.takeIf { data.status == DisplayStatus.AVAILABLE }?.let(words::ago),
			),
			isOwn = true,
			requestedAt = request.requestedAt?.let(words::ago),
			seasons = seasonsOf(request.seasons.map { it.number }),
			rootFolder = request.rootFolder,
			qualityProfile = request.profileName ?: data.requestedQuality,
			canCancel = request.cancellable,
			cancellation = data.cancellation,
			status = status.shown,
		)
	}

	@Suppress("LongParameterList")
	private fun steps(
		status: DisplayStatus,
		downloads: List<DownloadProgress>,
		requested: String? = null,
		answered: String? = null,
		available: String? = null,
	): List<RequestStep> {
		val first = RequestStep(Stage.Requested, Progress.Done, requested)
		val approved = RequestStep(Stage.Approved, Progress.Done, answered.takeIf { status == DisplayStatus.APPROVED })
		val upcoming = RequestStep(Stage.Available, Progress.Upcoming)
		return when (status) {
			DisplayStatus.DECLINED -> listOf(first, RequestStep(Stage.Declined, Progress.Current, answered))
			DisplayStatus.FAILED -> listOf(first, approved, RequestStep(Stage.Failed, Progress.Current, answered))
			DisplayStatus.APPROVED, DisplayStatus.PARTIALLY_AVAILABLE ->
				listOf(first, approved, RequestStep(Stage.Downloading, Progress.Upcoming), upcoming)

			DisplayStatus.DOWNLOADING -> listOf(first, approved, download(downloads), upcoming)
			DisplayStatus.AVAILABLE -> listOf(
				first,
				approved,
				RequestStep(Stage.Downloading, Progress.Done),
				RequestStep(Stage.Available, Progress.Done, available),
			)

			else -> listOf(
				first,
				RequestStep(Stage.Approved, Progress.Current),
				RequestStep(Stage.Downloading, Progress.Upcoming),
				upcoming,
			)
		}
	}

	/** A series comes in several files. The one that takes longest decides. */
	private fun download(downloads: List<DownloadProgress>): RequestStep {
		val total = downloads.total()
		return RequestStep(
			stage = Stage.Downloading,
			progress = Progress.Current,
			detail = dotted(
				downloads.mapNotNull { it.timeLeft }.maxOrNull()?.takeIf { it.isPositive() }?.let(text::timeLeft),
				total?.sizeBytes?.let(itemText::size),
			),
			fraction = total?.progress?.toFloat(),
		)
	}

	/** "1–3, 5" */
	private fun seasonsOf(numbers: List<Int>): String? {
		val runs = mutableListOf<IntRange>()
		for (number in numbers.distinct().sorted()) {
			val last = runs.lastOrNull()
			if (last != null && last.last == number - 1) runs[runs.lastIndex] = last.first..number else runs += number..number
		}
		return runs.joinToString(", ") { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }.ifEmpty { null }
	}
}
