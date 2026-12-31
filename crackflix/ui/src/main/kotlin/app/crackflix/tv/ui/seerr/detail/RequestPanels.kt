package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.FactPanel
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.look
import app.crackflix.tv.ui.component.tone
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.icon.TomatoIcon
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** What is known about a title nobody has requested. Facts that are not known leave no gap. */
@Composable
internal fun MetadataPanel(metadata: SeerrMetadata, status: RequestStatus) {
	val facts = listOfNotNull(
		metadata.release?.let { R.string.crackflix_seerr_detail_release to it },
		metadata.network?.let { R.string.crackflix_seerr_detail_network to it },
		metadata.language?.let { R.string.crackflix_seerr_detail_language to it },
		metadata.nextEpisode?.let { R.string.crackflix_seerr_detail_next_episode to it },
		metadata.budget?.let { R.string.crackflix_seerr_detail_budget to it },
		metadata.studio?.let { R.string.crackflix_seerr_detail_studio to it },
		metadata.qualityProfile?.let { R.string.crackflix_seerr_detail_quality to it },
	)
	FactPanel(stringResource(R.string.crackflix_seerr_detail_metadata), chip = stringResource(status.look.label), chipTone = status.tone) {
		Spacer(Modifier.height(16.px))
		if (metadata.stars != null || metadata.critics != null) {
			PanelRow(stringResource(R.string.crackflix_seerr_detail_score), isLast = facts.isEmpty()) { Scores(metadata) }
		}
		facts.forEachIndexed { index, (label, value) -> PanelRow(stringResource(label), value, isLast = index == facts.lastIndex) }
	}
}

@Composable
private fun RowScope.Scores(metadata: SeerrMetadata) {
	val style = rubik(500, 15)
	Row(horizontalArrangement = Arrangement.spacedBy(7.px), verticalAlignment = Alignment.CenterVertically) {
		if (metadata.stars != null) {
			val description = stringResource(R.string.crackflix_score_community, metadata.stars)
			Icon(CrackflixIcons.Star, 14.px, tint = CrackflixPalette.Star)
			Text(metadata.stars, style, Modifier.semantics { contentDescription = description })
		}
		if (metadata.stars != null && metadata.critics != null) {
			Box(Modifier.padding(horizontal = 3.px).size(1.px, 14.px).background(CrackflixTheme.colors.lift(.14f)))
		}
		if (metadata.critics != null) {
			val description = stringResource(R.string.crackflix_score_critics, metadata.critics)
			TomatoIcon(15.px)
			Text(metadata.critics, style, Modifier.semantics { contentDescription = description })
		}
	}
}

/** How far a request has come, with its most telling details. The status sheet has all of them. */
@Composable
internal fun RequestPanel(request: RequestInfo, status: RequestStatus) {
	val details = request.details()
	val title = stringResource(R.string.crackflix_seerr_detail_request_status)
	FactPanel(title, chip = stringResource(status.look.label), chipTone = status.tone) {
		RequestTimeline(request.steps, Modifier.padding(top = 22.px))
		if (details.isNotEmpty()) {
			Kicker(stringResource(R.string.crackflix_seerr_detail_request_details), Modifier.padding(top = 22.px, bottom = 6.px), size = 10.5)
			// The panel ends above the first row of cards.
			details.takeLast(PanelDetails).forEachIndexed { index, (label, value) ->
				PanelRow(label, value, isLast = index == minOf(details.size, PanelDetails) - 1, endPadding = 11)
			}
		}
	}
}

private const val PanelDetails = 3

/** Labels and values of what is known about a request, the least important ones first. */
@Composable
internal fun RequestInfo.details(): List<Pair<String, String>> {
	val by = stringResource(R.string.crackflix_seerr_detail_requested_by)
	return listOfNotNull(
		rootFolder?.let { stringResource(R.string.crackflix_seerr_detail_root_folder) to it },
		seasons?.let { stringResource(R.string.crackflix_seerr_detail_seasons) to it },
		qualityProfile?.let { stringResource(R.string.crackflix_seerr_detail_quality) to it },
		when {
			isOwn && requestedAt != null -> by to stringResource(R.string.crackflix_seerr_detail_you_at, requestedAt)
			isOwn -> by to stringResource(R.string.crackflix_seerr_detail_you)
			else -> requestedAt?.let { stringResource(R.string.crackflix_seerr_detail_requested_at) to it }
		},
	)
}

@Composable
internal fun PanelRow(label: String, value: String, isLast: Boolean, endPadding: Int = 0) = PanelRow(label, isLast, endPadding) {
	Text(value, rubik(500, 15), Modifier.weight(1f), align = TextAlign.End)
}

/** One line of a panel, tighter than the rows with an icon on the pages of the library. */
@Composable
private fun PanelRow(label: String, isLast: Boolean, endPadding: Int = 0, value: @Composable RowScope.() -> Unit) {
	val colors = CrackflixTheme.colors
	Box(Modifier.fillMaxWidth().height(1.px).background(colors.lift(.08f)))
	Row(
		Modifier.fillMaxWidth().padding(top = 13.px, bottom = (if (isLast) endPadding else 13).px).semantics(mergeDescendants = true) {},
		horizontalArrangement = Arrangement.spacedBy(16.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Text(label, rubik(400, 15), color = colors.ink(.55f))
		Row(Modifier.weight(1f), Arrangement.End, Alignment.CenterVertically, value)
	}
}

/** The stages of a request from top to bottom, joined by a line that is green as far as the request has come. */
@Composable
internal fun RequestTimeline(steps: List<RequestStep>, modifier: Modifier = Modifier) {
	Column(modifier) {
		steps.forEachIndexed { index, step -> TimelineRow(step, steps.getOrNull(index + 1)) }
	}
}

@Composable
private fun TimelineRow(step: RequestStep, next: RequestStep?) {
	val colors = CrackflixTheme.colors
	val isUpcoming = step.progress == RequestStep.Progress.Upcoming
	Row(
		Modifier.height(IntrinsicSize.Min).semantics(mergeDescendants = true) {},
		horizontalArrangement = Arrangement.spacedBy(14.px),
	) {
		Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
			StepMark(step)
			if (next != null) {
				val line = when {
					step.progress != RequestStep.Progress.Done -> SolidColor(colors.lift(.14f))
					next.progress == RequestStep.Progress.Done -> SolidColor(CrackflixPalette.Green)
					next.progress == RequestStep.Progress.Current -> Brush.verticalGradient(listOf(CrackflixPalette.Green, next.color))
					else -> SolidColor(colors.lift(.14f))
				}
				Box(Modifier.padding(top = 6.px).width(2.px).weight(1f).heightIn(min = 20.px).background(line))
			}
		}
		Column(Modifier.weight(1f).padding(top = (if (isUpcoming) 7 else if (step.detail == null && step.fraction == null) 8 else 0).px)) {
			Text(
				stringResource(step.label),
				rubik(if (isUpcoming) 400 else 500, 16),
				color = when {
					isUpcoming -> colors.ink(.45f)
					step.isProblem -> colors.chipRed.text
					step.progress == RequestStep.Progress.Current -> colors.chipCyan.text
					else -> colors.ink()
				},
			)
			if (step.fraction != null) {
				Row(Modifier.padding(top = 12.px), Arrangement.spacedBy(12.px), Alignment.CenterVertically) {
					ProgressBar(step.fraction, Modifier.weight(1f), height = 8)
					Text(stringResource(R.string.crackflix_seerr_detail_percent, (step.fraction * 100).toInt()), mono(400, 14), color = colors.ink(.72f))
				}
			}
			if (step.detail != null) {
				Text(
					step.detail.uppercase(),
					mono(400, 13),
					Modifier.padding(top = (if (step.fraction == null) 6 else 9).px),
					color = colors.ink(.42f),
				)
			}
			if (next != null) Spacer(Modifier.height((if (step.fraction == null) 16 else 18).px))
		}
	}
}

@Composable
private fun StepMark(step: RequestStep) {
	val colors = CrackflixTheme.colors
	val isUpcoming = step.progress == RequestStep.Progress.Upcoming
	val isCurrent = step.progress == RequestStep.Progress.Current
	Box(
		Modifier
			.size((if (isUpcoming) 34 else 32).px)
			.then(
				when {
					isUpcoming -> Modifier.background(colors.lift(.09f), CircleShape).border(1.px, colors.lift(.14f), CircleShape)
					else -> Modifier.background(step.color, CircleShape)
				},
			),
		contentAlignment = Alignment.Center,
	) {
		if (isCurrent) Box(Modifier.requiredSize(42.px).border(5.px, step.color.copy(alpha = .2f), CircleShape))
		Icon(
			step.icon,
			17.px,
			tint = when {
				isUpcoming -> colors.ink(.4f)
				isCurrent && !step.isProblem -> CrackflixPalette.OnCyan
				else -> CrackflixPalette.OnGreen
			},
			strokeWidth = 2.6f,
		)
	}
}

private val RequestStep.isProblem: Boolean
	get() = stage == RequestStep.Stage.Declined || stage == RequestStep.Stage.Failed

private val RequestStep.color: Color
	get() = when {
		isProblem -> CrackflixPalette.Red
		progress == RequestStep.Progress.Current -> CrackflixPalette.Cyan
		else -> CrackflixPalette.Green
	}

private val RequestStep.icon: CrackflixIcon
	get() = when {
		isProblem -> CrackflixIcons.X
		progress == RequestStep.Progress.Done -> CrackflixIcons.Check
		else -> when (stage) {
			RequestStep.Stage.Downloading -> CrackflixIcons.Download
			RequestStep.Stage.Available -> CrackflixIcons.Play
			else -> CrackflixIcons.Clock
		}
	}

private val RequestStep.label: Int
	get() {
		val isDone = progress == RequestStep.Progress.Done
		val isCurrent = progress == RequestStep.Progress.Current
		return when (stage) {
			RequestStep.Stage.Requested -> R.string.crackflix_seerr_detail_status_requested
			RequestStep.Stage.Approved ->
				if (isDone) R.string.crackflix_seerr_detail_status_approved else R.string.crackflix_seerr_detail_step_approval

			RequestStep.Stage.Downloading -> when {
				isDone -> R.string.crackflix_seerr_detail_step_downloaded
				isCurrent -> R.string.crackflix_seerr_detail_status_downloading
				else -> R.string.crackflix_seerr_detail_step_download
			}

			RequestStep.Stage.Available ->
				if (isCurrent) R.string.crackflix_seerr_detail_status_partial else R.string.crackflix_seerr_detail_status_available

			RequestStep.Stage.Declined -> R.string.crackflix_seerr_detail_status_declined
			RequestStep.Stage.Failed -> R.string.crackflix_seerr_detail_step_failed
		}
	}
