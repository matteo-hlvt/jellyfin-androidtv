package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DetailPage
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.StatusBar
import app.crackflix.tv.ui.detail.DetailActions
import app.crackflix.tv.ui.detail.DetailLayout
import app.crackflix.tv.ui.detail.DetailLoadingScreen
import app.crackflix.tv.ui.detail.DetailSheet
import app.crackflix.tv.ui.detail.DetailSheets
import app.crackflix.tv.ui.detail.HeroHeight
import app.crackflix.tv.ui.detail.HeroSection
import app.crackflix.tv.ui.detail.StatusPage
import app.crackflix.tv.ui.detail.TitleHero
import app.crackflix.tv.ui.detail.canFocusHero
import app.crackflix.tv.ui.detail.detailRows
import app.crackflix.tv.ui.detail.rememberOpenSheet
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px

/** The dialogs of the page. Trailers have the sheet of the other detail pages. */
private enum class TitleDialog { Request, Status }

/**
 * A movie or series as Seerr knows it, whether or not it is in the library: what it is, whether it is coming, and a way to ask for it.
 *
 * @param asks opens the request menu when the page appears, if the title can be requested. A page that comes back with it asks again.
 */
@Composable
fun SeerrTitleScreen(state: SeerrTitleState, actions: SeerrTitleActions, modifier: Modifier = Modifier, asks: Boolean = false) {
	var dialog by rememberSaveable { mutableStateOf<TitleDialog?>(null) }
	LaunchedEffect(Unit) {
		if (asks && TitleControl.Request in state.controls) dialog = TitleDialog.Request
	}
	val trailerSheet = rememberOpenSheet()
	val controls = state.controls
	val buttons = controls.map { it.asAction() }
	val onControl: (TitleControl) -> Unit = { control ->
		when (control) {
			TitleControl.Play -> actions.onPlay()
			TitleControl.Request -> dialog = TitleDialog.Request
			TitleControl.Status -> dialog = TitleDialog.Status
			TitleControl.Refresh -> actions.onRefresh()
			TitleControl.Trailer -> state.trailers.singleOrNull()?.let { actions.onTrailer(it.id) } ?: run { trailerSheet.value = TrailerSheet }
		}
	}
	val hero = Section(HeroSection, HeroHeight, canFocus = canFocusHero(buttons)) {
		TitleHero(
			info = state.info,
			actions = buttons,
			onAction = {},
			posterOverlay = { PosterStatus(state.status, isDimmed = state.play == null) },
			panel = panelOf(state),
			actionRow = { group, placed -> TitleControls(state, controls, group, placed, onControl) },
		)
	}
	val rows = detailRows(state.rows, actions.onCard, onEndReached = actions.onRowEnd)
	DetailPage(state.info.backdrop, state.breadcrumb, listOf(hero) + rows, modifier)

	val close = { dialog = null }
	if (dialog != null) {
		DisposableEffect(actions) {
			actions.onDialog(true)
			onDispose { actions.onDialog(false) }
		}
	}
	when (dialog) {
		TitleDialog.Request -> OpenRequestMenu(state, actions, close)
		TitleDialog.Status -> if (state.request != null) {
			RequestStatusSheet(state.request, state.request.status ?: state.status, state.info, actions.onCancelRequest, close)
		} else {
			LaunchedEffect(Unit) { close() }
		}

		null -> Unit
	}
	DetailSheets(
		mapOf(TrailerSheet to DetailSheet.Trailers(state.trailers)),
		trailerSheet,
		state.info.title,
		DetailActions(onTrailer = actions.onTrailer),
	)
}

private const val TrailerSheet = "trailers"

/** Shows the menu for as long as there is something to request and the request has not come to an end. */
@Composable
private fun OpenRequestMenu(state: SeerrTitleState, actions: SeerrTitleActions, onDismiss: () -> Unit) {
	val menu = state.menu
	val hasEnded = state.submission == RequestSubmission.Submitted || state.submission == RequestSubmission.ProfileChanged
	// The result of an earlier request must not close a menu that has only just been opened.
	var wasOpen by rememberSaveable { mutableStateOf(false) }
	LaunchedEffect(Unit) { actions.onMenu() }
	LaunchedEffect(hasEnded, menu == null) {
		if (menu == null || (hasEnded && wasOpen)) onDismiss() else if (!hasEnded) wasOpen = true
	}
	if (menu == null) return
	val submission = if (hasEnded) RequestSubmission.Idle else state.submission
	if (menu.seasons == null) {
		MovieRequestDialog(state.info, state.status, menu, submission, actions, onDismiss)
	} else {
		SeriesRequestDialog(state.info, state.status, menu, menu.seasons, submission, actions, onDismiss)
	}
}

private fun panelOf(state: SeerrTitleState): (@Composable BoxScope.(FocusGroup) -> Unit)? = when {
	state.request != null -> { _ -> RequestPanel(state.request, state.request.status ?: state.status) }
	state.metadata != SeerrMetadata() -> { _ -> MetadataPanel(state.metadata, state.status) }
	else -> null
}

/** Names the state on the poster, and dims artwork of something that cannot be watched yet. */
@Composable
private fun BoxScope.PosterStatus(status: RequestStatus, isDimmed: Boolean) {
	if (isDimmed) Box(Modifier.fillMaxSize().background(Color(0xFF0A0E18).copy(alpha = .45f)))
	StatusBar(status, Modifier.align(Alignment.BottomStart), mono(600, 13, 1, .12), 15.px)
}

/** Stands in for the page until its title has loaded. */
@Composable
fun SeerrTitleLoadingScreen(breadcrumb: List<String>, modifier: Modifier = Modifier) =
	DetailLoadingScreen(DetailLayout.Movie, breadcrumb, modifier)

/** Why the page has nothing to show. */
enum class SeerrTitleProblem { Failed, Offline, Missing }

/**
 * Takes the place of a title that could not be loaded.
 *
 * @param onBack leaves the page. It is the only way on when Seerr does not know the title any more.
 */
@Composable
fun SeerrTitleProblemScreen(
	problem: SeerrTitleProblem,
	breadcrumb: List<String>,
	onRetry: () -> Unit,
	onBack: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val notice = when (problem) {
		SeerrTitleProblem.Failed -> Notice(
			NoticeKind.Error,
			stringResource(R.string.crackflix_seerr_detail_problem_failed_title),
			stringResource(R.string.crackflix_seerr_detail_problem_failed_message),
			stringResource(R.string.crackflix_seerr_detail_try_again),
		)

		SeerrTitleProblem.Offline -> Notice(
			NoticeKind.Offline,
			stringResource(R.string.crackflix_seerr_detail_problem_offline_title),
			stringResource(R.string.crackflix_seerr_detail_problem_offline_message),
			stringResource(R.string.crackflix_seerr_detail_try_again),
		)

		SeerrTitleProblem.Missing -> Notice(
			NoticeKind.Empty,
			stringResource(R.string.crackflix_seerr_detail_problem_missing_title),
			stringResource(R.string.crackflix_seerr_detail_problem_missing_message),
			stringResource(R.string.crackflix_seerr_detail_go_back),
		)
	}
	StatusPage(breadcrumb, breadcrumbTop = 96, modifier) {
		NoticePanel(
			notice,
			Modifier.padding(start = RailWidth.px),
			onAction = if (problem == SeerrTitleProblem.Missing) onBack else onRetry,
		)
	}
}
