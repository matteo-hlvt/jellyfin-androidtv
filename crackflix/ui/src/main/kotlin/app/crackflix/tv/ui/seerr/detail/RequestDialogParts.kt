package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.control
import app.crackflix.tv.ui.component.look
import app.crackflix.tv.ui.component.tone
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusHalo
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** What a request dialog is about: poster, title and where it stands. */
@Composable
internal fun RequestHeader(kicker: String, info: TitleInfo, facts: List<String>, status: RequestStatus, note: String? = null) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(11.px)
	Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(20.px)) {
		Artwork(info.poster, Modifier.size(90.px, 134.px).clip(shape).border(1.px, colors.lift(.1f), shape))
		Column(Modifier.weight(1f).padding(top = 3.px)) {
			Kicker(kicker)
			Text(info.title, rubik(600, 30, 1.1, -.014), Modifier.padding(top = 13.px).semantics { heading() }, maxLines = 2)
			if (facts.isNotEmpty()) Facts(facts, rubik(400, 16), Modifier.padding(top = 13.px), colors.ink(.58f), gap = 12.px)
			if (note != null) Kicker(note, Modifier.padding(top = 16.px))
		}
		TintedChip(stringResource(status.look.label), status.tone, height = 30, padding = 11, radius = 9, style = rubik(500, 12))
	}
}

/** Hides a dialog while another one is open on top of it. Its glass would let both show at the same time. */
internal fun Modifier.setAside(isCovered: Boolean): Modifier =
	if (isCovered) alpha(0f).semantics { hideFromAccessibility() } else this

/** Whether the choices in the menu can still be changed. */
internal val RequestSubmission.isEditable: Boolean
	get() = this == RequestSubmission.Idle || this == RequestSubmission.NotArrived || this is RequestSubmission.Failed

private val RequestSubmission.isBusy: Boolean get() = this == RequestSubmission.Sending || this == RequestSubmission.Checking

/**
 * Confirms a request once. From the press until [submission] changes it counts as being sent, so an impatient second press does not
 * request the title twice.
 */
internal class Confirmation(val submission: RequestSubmission, val confirm: () -> Unit)

@Composable
internal fun rememberConfirmation(submission: RequestSubmission, onRequest: () -> Unit, onCheck: () -> Unit): Confirmation {
	var isPressed by remember(submission) { mutableStateOf(false) }
	val isUnverified = submission == RequestSubmission.Unverified
	val current = when {
		!isPressed -> submission
		isUnverified -> RequestSubmission.Checking
		else -> RequestSubmission.Sending
	}
	return Confirmation(current) {
		if (!current.isBusy) {
			isPressed = true
			if (isUnverified) onCheck() else onRequest()
		}
	}
}

/**
 * The end of a request dialog: how the request is doing, a note, and the buttons.
 *
 * Focus stays on the confirm button while it reports progress. If it moved to the button beside it, a second press would close the
 * dialog.
 *
 * @param label what the confirm button says as long as nothing has been sent.
 * @param isReady whether the choices add up to something that can be requested.
 */
@Composable
internal fun RequestFooter(
	confirmation: Confirmation,
	label: String,
	isReady: Boolean,
	note: String?,
	onExit: (Move) -> Boolean,
	onDismiss: () -> Unit,
) {
	val submission = confirmation.submission
	val isOffered = when (submission) {
		is RequestSubmission.Failed -> submission.reason.canRetry && isReady
		RequestSubmission.Idle, RequestSubmission.NotArrived -> isReady
		else -> true
	}
	SubmissionNotice(submission)
	val confirmKey = "confirm".takeIf { isOffered }
	val buttons = rememberFocusGroup(ButtonsGroup, listOf("cancel", confirmKey), homeKey = confirmKey)
	DialogFooter(buttons, note = note, onExit = onExit) {
		// Once a request is on its way or out of the question, there is nothing left to cancel.
		val isOpen = submission.isEditable && (submission as? RequestSubmission.Failed)?.reason?.canRetry != false
		val way = if (isOpen) R.string.crackflix_seerr_detail_cancel else R.string.crackflix_seerr_detail_close
		SecondaryButton(stringResource(way), buttons, "cancel", Modifier.height(60.px), onPress = onDismiss)
		ConfirmButton(
			text = when (submission) {
				RequestSubmission.Sending -> stringResource(R.string.crackflix_seerr_detail_requesting)
				RequestSubmission.Checking -> stringResource(R.string.crackflix_seerr_detail_checking)
				RequestSubmission.Unverified -> stringResource(R.string.crackflix_seerr_detail_check_again)
				RequestSubmission.NotArrived -> stringResource(R.string.crackflix_seerr_detail_try_again)
				is RequestSubmission.Failed -> if (submission.reason.canRetry) stringResource(R.string.crackflix_seerr_detail_try_again) else label
				else -> label
			},
			icon = when (submission) {
				RequestSubmission.Idle -> CrackflixIcons.Download
				RequestSubmission.Sending, RequestSubmission.Checking -> CrackflixIcons.Hourglass
				is RequestSubmission.Failed -> if (submission.reason.canRetry) CrackflixIcons.RefreshCw else CrackflixIcons.Download
				else -> CrackflixIcons.RefreshCw
			},
			group = buttons,
			isEnabled = isOffered,
			isBusy = submission.isBusy,
			onPress = confirmation.confirm,
		)
	}
}

/** Id of the buttons at the bottom of a request dialog. */
internal const val ButtonsGroup = "buttons"

/** The button that sends a request. It only turns solid once it has focus, because the choices above it come first. */
@Composable
private fun ConfirmButton(text: String, icon: CrackflixIcon, group: FocusGroup, isEnabled: Boolean, isBusy: Boolean, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused("confirm")
	val shape = RoundedCornerShape(15.px)
	val isSolid = focused && !isBusy
	val tint = when {
		isSolid -> colors.onSolid
		isBusy -> colors.ink(.6f)
		else -> colors.ink(if (isEnabled) 1f else .22f)
	}
	Row(
		Modifier
			.height(60.px)
			.control(group, "confirm", isEnabled, onPress)
			.semantics { if (isBusy) disabled() }
			.focusHalo(rememberFocusTransition(focused && isEnabled), shape, 15.px)
			.background(if (isSolid) colors.solid else colors.ink(if (isEnabled && !isBusy) .13f else .06f), shape)
			.then(if (isSolid) Modifier else Modifier.border(1.px, colors.lift(if (isEnabled) .12f else .05f), shape))
			.padding(horizontal = 29.px),
		horizontalArrangement = Arrangement.spacedBy(11.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(icon, 21.px, tint = tint, strokeWidth = 2.4f)
		Text(text, rubik(600, 19), color = tint)
	}
}

/** Says why a request is not finished, for everything the confirm button cannot say on its own. */
@Composable
private fun SubmissionNotice(submission: RequestSubmission) = when (submission) {
	RequestSubmission.Checking ->
		InlineNotice(stringResource(R.string.crackflix_seerr_detail_checking_note), ChipTone.Cyan, CrackflixIcons.Clock)

	RequestSubmission.Unverified ->
		InlineNotice(stringResource(R.string.crackflix_seerr_detail_unverified_note), ChipTone.Amber, CrackflixIcons.CircleHelp)

	RequestSubmission.NotArrived ->
		InlineNotice(stringResource(R.string.crackflix_seerr_detail_not_arrived_note), ChipTone.Amber, CrackflixIcons.Info)

	is RequestSubmission.Failed -> InlineNotice(
		submission.message ?: stringResource(
			when (submission.reason) {
				RequestFailure.QuotaReached -> R.string.crackflix_seerr_detail_failed_quota
				RequestFailure.NotAllowed -> R.string.crackflix_seerr_detail_failed_permission
				RequestFailure.AlreadyRequested -> R.string.crackflix_seerr_detail_failed_duplicate
				RequestFailure.Declined -> R.string.crackflix_seerr_detail_failed_declined
				RequestFailure.Offline -> R.string.crackflix_seerr_detail_failed_offline
			},
		),
		ChipTone.Red,
		if (submission.reason == RequestFailure.Offline) CrackflixIcons.WifiOff else CrackflixIcons.TriangleAlert,
	)

	else -> Unit
}

/** A tinted message inside a dialog. */
@Composable
internal fun InlineNotice(text: String, tone: ChipTone, icon: CrackflixIcon, modifier: Modifier = Modifier) {
	val tint = CrackflixTheme.colors.chip(tone)
	val shape = RoundedCornerShape(13.px)
	Box(modifier.padding(top = 14.px)) {
		Row(
			Modifier
				.fillMaxWidth()
				.background(tint.fill, shape)
				.border(1.px, tint.border, shape)
				.padding(horizontal = 18.px, vertical = 15.px)
				.semantics { liveRegion = LiveRegionMode.Polite },
			horizontalArrangement = Arrangement.spacedBy(15.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(icon, 20.px, tint = tint.text)
			Text(text, rubik(400, 16, 1.4), Modifier.weight(1f), color = tint.text, maxLines = 3)
		}
	}
}
