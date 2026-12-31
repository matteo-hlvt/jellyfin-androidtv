package app.crackflix.tv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Where the app stands with updates, and the one or two things to do about it. */
@Composable
internal fun UpdateCard(status: UpdateStatus, group: FocusGroup, modifier: Modifier = Modifier, onAction: (UpdateAction) -> Unit) {
	Row(
		modifier.cardFill(isHighlighted = status.isNews).padding(horizontal = 37.px),
		horizontalArrangement = Arrangement.spacedBy(40.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Column(Modifier.weight(1f)) {
			val badge = status.badge
			TintedChip(
				stringResource(badge.label).uppercase(),
				badge.tone,
				// Only the state is announced, not every percent of a download.
				Modifier.semantics { liveRegion = LiveRegionMode.Polite },
				height = 29,
				padding = 12,
				style = mono(500, 11, 1, .12),
				icon = badge.icon,
				iconSize = 14,
			)
			Text(status.title, rubik(600, 40, 1, -.02), Modifier.padding(top = 18.px).semantics { heading() })
			val message = status.message
			val details = Modifier.padding(top = 14.px)
			if (message != null) {
				Text(message, rubik(400, 16, 1.5), details.widthIn(max = 900.px), color = CrackflixTheme.colors.ink(.62f), maxLines = 2)
			} else if (status is UpdateStatus.Downloading || status.facts.isNotEmpty()) {
				Row(details, Arrangement.spacedBy(20.px), Alignment.CenterVertically) {
					if (status is UpdateStatus.Downloading && status.fraction != null) DownloadProgress(status.fraction)
					UpdateFacts(status.facts)
				}
			}
		}
		status.actions.takeIf { it.isNotEmpty() }?.let { actions ->
			Row(horizontalArrangement = Arrangement.spacedBy(16.px), verticalAlignment = Alignment.CenterVertically) {
				actions.forEach { action ->
					val key = updateKey(actions, action)
					if (action.isPrimary) {
						PrimaryButton(stringResource(action.label), group, key, icon = action.icon) { onAction(action) }
					} else {
						SecondaryButton(stringResource(action.label), group, key, icon = action.icon) { onAction(action) }
					}
				}
			}
		}
	}
}

@Composable
private fun Modifier.cardFill(isHighlighted: Boolean): Modifier {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(20.px)
	if (!isHighlighted) return background(colors.lift(.04f), shape).border(1.px, colors.lift(.08f), shape)
	val gradient = cssLinearGradient(
		118f,
		0f to CrackflixPalette.Cyan.copy(alpha = .16f),
		.62f to CrackflixPalette.Pink.copy(alpha = .09f),
		1f to colors.lift(.03f),
	)
	val hairline = if (colors.isLight) colors.chipCyan.border else CrackflixPalette.Cyan.copy(alpha = .28f)
	return background(gradient, shape).border(1.px, hairline, shape)
}

@Composable
private fun DownloadProgress(fraction: Float) {
	Row(horizontalArrangement = Arrangement.spacedBy(14.px), verticalAlignment = Alignment.CenterVertically) {
		ProgressBar(fraction, Modifier.width(320.px))
		val percent = (fraction.coerceIn(0f, 1f) * 100).toInt()
		Text(stringResource(R.string.crackflix_settings_update_percent, percent), mono(500, 14), color = CrackflixTheme.colors.ink(.9f))
	}
}

@Composable
private fun UpdateFacts(facts: List<String>) {
	val style = mono(400, 14)
	val tint = CrackflixTheme.colors.ink(.5f)
	Row(horizontalArrangement = Arrangement.spacedBy(14.px)) {
		facts.forEachIndexed { index, fact ->
			if (index > 0) Text("·", style, Modifier.alpha(.4f), color = tint)
			Text(fact.uppercase(), style, color = tint)
		}
	}
}

private class StatusBadge(val label: Int, val tone: ChipTone, val icon: CrackflixIcon)

private val UpdateStatus.badge: StatusBadge
	get() = when (this) {
		is UpdateStatus.Available -> StatusBadge(R.string.crackflix_settings_update_available, ChipTone.Cyan, CrackflixIcons.CircleArrowUp)
		is UpdateStatus.Checking -> StatusBadge(R.string.crackflix_settings_update_checking, ChipTone.Neutral, CrackflixIcons.RefreshCw)
		is UpdateStatus.UpToDate -> StatusBadge(R.string.crackflix_settings_update_current, ChipTone.Green, CrackflixIcons.CircleCheck)
		is UpdateStatus.Downloading -> StatusBadge(R.string.crackflix_settings_update_downloading, ChipTone.Cyan, CrackflixIcons.Download)
		is UpdateStatus.Ready -> StatusBadge(R.string.crackflix_settings_update_ready, ChipTone.Green, CrackflixIcons.CircleCheck)
		is UpdateStatus.Installing -> StatusBadge(R.string.crackflix_settings_update_installing, ChipTone.Cyan, CrackflixIcons.Package)
		is UpdateStatus.Failed -> StatusBadge(R.string.crackflix_settings_update_failed, ChipTone.Red, CrackflixIcons.TriangleAlert)
		is UpdateStatus.Unavailable -> StatusBadge(R.string.crackflix_settings_update_unavailable, ChipTone.Neutral, CrackflixIcons.Info)
	}

/** Whether there is a new version, which gives the card its colour. */
private val UpdateStatus.isNews: Boolean
	get() = when (this) {
		is UpdateStatus.Available, is UpdateStatus.Downloading, is UpdateStatus.Ready, is UpdateStatus.Installing -> true
		is UpdateStatus.Checking, is UpdateStatus.UpToDate, is UpdateStatus.Failed, is UpdateStatus.Unavailable -> false
	}

private val UpdateStatus.title: String
	@Composable get() = when (this) {
		is UpdateStatus.Available -> stringResource(R.string.crackflix_settings_update_version, version)
		is UpdateStatus.Downloading -> stringResource(R.string.crackflix_settings_update_version, version)
		is UpdateStatus.Ready -> stringResource(R.string.crackflix_settings_update_version, version)
		is UpdateStatus.Installing -> stringResource(R.string.crackflix_settings_update_version, version)
		is UpdateStatus.UpToDate -> stringResource(R.string.crackflix_settings_update_version, installed)
		is UpdateStatus.Unavailable -> stringResource(R.string.crackflix_settings_update_version, installed)
		is UpdateStatus.Checking -> stringResource(R.string.crackflix_settings_update_checking_title)
		is UpdateStatus.Failed -> stringResource(R.string.crackflix_settings_update_failed_title)
	}

/** Takes the place of the facts when there is something to explain. */
private val UpdateStatus.message: String?
	@Composable get() = when (this) {
		is UpdateStatus.Failed -> message
		is UpdateStatus.Unavailable -> stringResource(R.string.crackflix_settings_update_unavailable_message)
		else -> null
	}
