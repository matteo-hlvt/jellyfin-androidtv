package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything about a request that has been made, with a way to take it back. The page closes it when the request is gone. */
@Composable
fun RequestStatusSheet(
	request: RequestInfo,
	status: RequestStatus,
	info: TitleInfo,
	onCancelRequest: () -> Unit,
	onDismiss: () -> Unit,
) {
	val title = stringResource(R.string.crackflix_seerr_detail_request_status)
	var isConfirming by rememberSaveable { mutableStateOf(false) }
	val cancellation = request.cancellation
	val canCancel = request.canCancel && cancellation != Cancellation.Sending
	val asksToConfirm = isConfirming && canCancel
	Dialog(title, onDismiss, Modifier.setAside(asksToConfirm), entry = ButtonsGroup) {
		RequestHeader(title, info, emptyList(), status)
		RequestTimeline(request.steps, Modifier.padding(start = 4.px, top = 28.px, end = 4.px))
		val details = request.details()
		if (details.isNotEmpty()) {
			Kicker(stringResource(R.string.crackflix_seerr_detail_request_details), Modifier.padding(top = 26.px, bottom = 8.px))
			details.forEachIndexed { index, (label, value) -> PanelRow(label, value, isLast = index == details.lastIndex) }
		}
		if (cancellation is Cancellation.Failed) {
			InlineNotice(
				cancellation.message ?: stringResource(R.string.crackflix_seerr_detail_cancel_failed),
				ChipTone.Red,
				CrackflixIcons.TriangleAlert,
				Modifier.padding(top = 12.px),
			)
		}
		val buttons = rememberFocusGroup(ButtonsGroup, listOf("close", "cancel-request".takeIf { canCancel }))
		DialogFooter(buttons, Modifier.padding(top = 8.px)) {
			SecondaryButton(stringResource(R.string.crackflix_seerr_detail_close), buttons, "close", onPress = onDismiss)
			if (request.canCancel) {
				SecondaryButton(
					stringResource(if (canCancel) R.string.crackflix_seerr_detail_cancel_request else R.string.crackflix_seerr_detail_cancelling),
					buttons,
					"cancel-request",
					active = ChipTone.Red,
					enabled = canCancel,
				) { isConfirming = true }
			}
		}
	}
	if (asksToConfirm) {
		CancelConfirmation(
			info.title,
			request.seasons,
			onConfirm = {
				isConfirming = false
				onCancelRequest()
			},
			onDismiss = { isConfirming = false },
		)
	}
}

@Composable
private fun CancelConfirmation(name: String, seasons: String?, onConfirm: () -> Unit, onDismiss: () -> Unit) {
	val title = stringResource(R.string.crackflix_seerr_detail_cancel_title)
	Dialog(title, onDismiss, width = 680, entry = ButtonsGroup) {
		Text(title, rubik(600, 30, 1.15, -.014), Modifier.semantics { heading() }, maxLines = 2)
		Text(
			when {
				seasons == null -> stringResource(R.string.crackflix_seerr_detail_cancel_message, name)
				seasons.toIntOrNull() != null -> stringResource(R.string.crackflix_seerr_detail_cancel_season, name, seasons)
				else -> stringResource(R.string.crackflix_seerr_detail_cancel_seasons, name, seasons)
			},
			rubik(400, 18, 1.55),
			Modifier.padding(top = 14.px, bottom = 10.px),
			color = CrackflixTheme.colors.ink(.66f),
			maxLines = 6,
		)
		// Focus starts on the way out.
		val buttons = rememberFocusGroup(ButtonsGroup, listOf("keep", "cancel-request"))
		DialogFooter(buttons) {
			SecondaryButton(stringResource(R.string.crackflix_seerr_detail_cancel_keep), buttons, "keep", onPress = onDismiss)
			SecondaryButton(
				stringResource(R.string.crackflix_seerr_detail_cancel_request),
				buttons,
				"cancel-request",
				active = ChipTone.Red,
				onPress = onConfirm,
			)
		}
	}
}
