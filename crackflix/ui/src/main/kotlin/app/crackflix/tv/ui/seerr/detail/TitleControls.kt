package app.crackflix.tv.ui.seerr.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.IconButton
import app.crackflix.tv.ui.component.LocalPageGroup
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.control
import app.crackflix.tv.ui.component.look
import app.crackflix.tv.ui.detail.HeroSection
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** A button below the description. */
internal enum class TitleControl { Play, Request, Status, Refresh, Trailer }

private val RequestStatus.isUnderway: Boolean
	get() = this == RequestStatus.Requested || this == RequestStatus.Approved || this == RequestStatus.Downloading

/** The buttons that make sense for a title, starting with what most people came for. There is always one, so that focus has a place. */
internal val SeerrTitleState.controls: List<TitleControl>
	get() {
		val canRequest = menu != null && status != RequestStatus.Unknown
		val request = TitleControl.Request.takeIf { canRequest }
		val progress = TitleControl.Status.takeIf { this.request != null }
		val buttons = listOfNotNull(TitleControl.Play.takeIf { play != null }) +
			(if (status.isUnderway) listOfNotNull(progress, request) else listOfNotNull(request, progress)) +
			listOfNotNull(
				TitleControl.Refresh.takeIf { status == RequestStatus.Unknown },
				TitleControl.Trailer.takeIf { trailers.isNotEmpty() },
			)
		return buttons.ifEmpty { listOf(TitleControl.Refresh) }
	}

private val TitleControl.key: String get() = name.lowercase()

/** Describes a control to the hero, which only needs to know what can take focus. */
internal fun TitleControl.asAction() = DetailAction(key, key)

/** Buttons of a title from Seerr, or the reason why the most important one is not there. */
@Composable
internal fun TitleControls(
	state: SeerrTitleState,
	controls: List<TitleControl>,
	group: FocusGroup,
	modifier: Modifier = Modifier,
	onPress: (TitleControl) -> Unit,
) {
	val section = LocalPageGroup.current.focusedKey
	// Coming back up from the rows starts at the first button again.
	LaunchedEffect(section) { if (section != null && section != HeroSection) group.reset() }
	Row(
		modifier.focusGroup(group, FocusLayout.Row),
		horizontalArrangement = Arrangement.spacedBy(12.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		val note = when {
			state.status == RequestStatus.Unknown -> stringResource(R.string.crackflix_seerr_detail_unknown_note)
			state.menu != null -> null
			state.blockedReason != null -> state.blockedReason
			state.status == RequestStatus.NotInLibrary && state.request == null -> stringResource(R.string.crackflix_seerr_detail_blocked_note)
			else -> null
		}
		// What can be watched comes before what cannot be requested.
		val isAside = state.play != null
		if (note != null && !isAside) UnavailableNote(note)
		// What the page is about. Once that is underway, a bright trailer button beside it would look as if it had focus.
		val main = controls.firstOrNull { it != TitleControl.Status && !(it == TitleControl.Trailer && TitleControl.Status in controls) }
		val isCrowded = TitleControl.Play in controls && TitleControl.Status in controls
		for (control in controls) {
			val label = state.label(control)
			val icon = state.icon(control)
			val press = { onPress(control) }
			when (control) {
				TitleControl.Status -> StatusButton(label, icon, group, control.key, press)
				// Beside a way to watch and a request there is no room for its name.
				TitleControl.Trailer if isCrowded -> IconButton(icon, label, group, control.key, size = 62, onPress = press)
				main -> PrimaryButton(label, group, control.key, icon = icon, isIconFilled = control == TitleControl.Play, onPress = press)
				else -> SecondaryButton(label, group, control.key, icon = icon, onPress = press)
			}
		}
		if (note != null && isAside) UnavailableNote(note)
	}
}

private fun SeerrTitleState.icon(control: TitleControl): CrackflixIcon = when (control) {
	TitleControl.Play -> CrackflixIcons.Play
	TitleControl.Request -> CrackflixIcons.Download
	TitleControl.Status -> (request?.status ?: status).let { if (it.isUnderway) CrackflixIcons.MonitorOff else it.look.icon }
	TitleControl.Refresh -> CrackflixIcons.RefreshCw
	TitleControl.Trailer -> CrackflixIcons.Clapperboard
}

@Composable
private fun SeerrTitleState.label(control: TitleControl): String = when (control) {
	TitleControl.Play -> play.orEmpty()
	TitleControl.Request -> requestLabel()
	TitleControl.Status -> stringResource((request?.status ?: status).label)
	TitleControl.Refresh -> stringResource(R.string.crackflix_seerr_detail_check_again)
	TitleControl.Trailer -> stringResource(R.string.crackflix_seerr_detail_trailer)
}

@Composable
private fun SeerrTitleState.requestLabel(): String = stringResource(
	when {
		submission == RequestSubmission.Sending || submission == RequestSubmission.Checking -> R.string.crackflix_seerr_detail_requesting
		status == RequestStatus.PartiallyAvailable || status == RequestStatus.Available || status.isUnderway ->
			R.string.crackflix_seerr_detail_request_more

		else -> R.string.crackflix_seerr_detail_request
	},
)

/** Tells how a request is doing. It is quieter than the other buttons, because all it leads to is the request itself. */
@Composable
private fun StatusButton(text: String, icon: CrackflixIcon, group: FocusGroup, key: String, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val shape = RoundedCornerShape(15.px)
	val tint = colors.ink(if (focused) .9f else .5f)
	Row(
		Modifier
			.height(62.px)
			.control(group, key, enabled = true, onPress)
			.focusRing(rememberFocusTransition(focused), shape, 15.px)
			.background(colors.lift(if (focused) .13f else .07f), shape)
			.border(1.px, colors.lift(.1f), shape)
			.padding(horizontal = 27.px),
		horizontalArrangement = Arrangement.spacedBy(11.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(icon, 20.px, tint = tint)
		Text(text, CrackflixType.SecondaryButton, color = tint)
	}
}

/** The name of a state inside a sentence or button. Chips and poster bars have one in capitals. */
@get:StringRes
private val RequestStatus.label: Int
	get() = when (this) {
		RequestStatus.Unknown -> R.string.crackflix_seerr_detail_status_unknown
		RequestStatus.NotInLibrary -> R.string.crackflix_seerr_detail_status_missing
		RequestStatus.Requested -> R.string.crackflix_seerr_detail_status_requested
		RequestStatus.Approved -> R.string.crackflix_seerr_detail_status_approved
		RequestStatus.Downloading -> R.string.crackflix_seerr_detail_status_downloading
		RequestStatus.PartiallyAvailable -> R.string.crackflix_seerr_detail_status_partial
		RequestStatus.Available -> R.string.crackflix_seerr_detail_status_available
		RequestStatus.Declined -> R.string.crackflix_seerr_detail_status_declined
		RequestStatus.Failed -> R.string.crackflix_seerr_detail_status_failed
	}

@Composable
private fun UnavailableNote(text: String) {
	val colors = CrackflixTheme.colors
	Row(
		Modifier.height(62.px).padding(end = 12.px),
		horizontalArrangement = Arrangement.spacedBy(13.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(CrackflixIcons.Info, 22.px, tint = colors.ink(.5f))
		Text(text, rubik(400, 17, 1.4), Modifier.widthIn(max = 380.px), color = colors.ink(.66f), maxLines = 2)
	}
}
