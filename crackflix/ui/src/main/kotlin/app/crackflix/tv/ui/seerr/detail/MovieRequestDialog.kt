package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.readFirst
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.px

/**
 * Asks for a movie. Most people only confirm: the options are there for profiles that may change them.
 *
 * @param submission how the request is doing. Once it has arrived, the page closes the dialog.
 */
@Composable
fun MovieRequestDialog(
	info: TitleInfo,
	status: RequestStatus,
	menu: RequestMenu,
	submission: RequestSubmission,
	actions: SeerrTitleActions,
	onDismiss: () -> Unit,
) {
	val title = stringResource(R.string.crackflix_seerr_detail_menu_movie)
	val confirmation = rememberConfirmation(submission, { actions.onRequest(emptySet()) }, actions.onCheckRequest)
	val isLocked = !confirmation.submission.isEditable
	val keys = menu.optionKeys.map { key -> key.takeIf { !isLocked } }
	val picking = rememberPicking(menu, isLocked)
	val entry = if (keys.any { it != null }) "list" else ButtonsGroup
	Dialog(title, onDismiss, Modifier.readFirst(confirmation.submission).setAside(picking.value != null), entry = entry) { focus ->
		RequestHeader(title, info, menu.facts, status)
		Spacer(Modifier.height(26.px))
		val list = rememberFocusGroup("list", keys)
		Box(Modifier.focusGroup(list, FocusLayout.Column) { it == Move.Down && focus.focus(ButtonsGroup) }) {
			RequestOptionRows(
				menu,
				list,
				isLocked,
				actions,
				onPick = { picking.value = it },
				kicker = stringResource(R.string.crackflix_seerr_detail_options),
			)
		}
		RequestFooter(
			confirmation = confirmation,
			label = title,
			isReady = menu.isLoaded,
			note = menu.terms?.let { terms ->
				val canCancel = !isLocked && terms !is RequestTerms.Quota
				if (canCancel) stringResource(R.string.crackflix_seerr_detail_back_to_cancel, terms.text) else terms.text
			},
			onExit = { it == Move.Up && focus.focus("list") },
			onDismiss = onDismiss,
		)
	}
	RequestOptionPicker(menu, picking, actions)
}

/** What the footer or header says about how the request will be handled. */
internal val RequestTerms.text: String
	@Composable get() = when (this) {
		RequestTerms.AutoApproved -> stringResource(R.string.crackflix_seerr_detail_terms_auto)
		RequestTerms.NeedsApproval -> stringResource(R.string.crackflix_seerr_detail_terms_approval)
		is RequestTerms.Quota -> text
	}
