package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.ListRow
import app.crackflix.tv.ui.component.RowDivider
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.readFirst
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * Asks for seasons of a series. The selection lives here and starts anew each time the dialog opens; everything else comes from
 * [menu].
 *
 * @param submission how the request is doing. Once it has arrived, the page closes the dialog.
 */
@Composable
fun SeriesRequestDialog(
	info: TitleInfo,
	status: RequestStatus,
	menu: RequestMenu,
	choice: SeasonChoice,
	submission: RequestSubmission,
	actions: SeerrTitleActions,
	onDismiss: () -> Unit,
) {
	val title = stringResource(R.string.crackflix_seerr_detail_menu_series)
	var picked by rememberSaveable { mutableStateOf(choice.preselected.toList()) }
	var isChoosingOptions by rememberSaveable { mutableStateOf(false) }
	val requestable = choice.seasons.filter { it.isRequestable }
	// A season can be taken by somebody else while this dialog is open.
	val selected = requestable.filter { !choice.allowsPartial || it.id in picked }
	val request = { actions.onRequest(selected.mapTo(LinkedHashSet()) { it.id }) }
	val confirmation = rememberConfirmation(submission, request, actions.onCheckRequest)
	val isLocked = !confirmation.submission.isEditable
	val hasOptions = menu.options.isNotEmpty() || menu.notify != null

	val keys = seasonKeys(choice) + OptionsKey.takeIf { hasOptions }
	val open = keys.map { key -> key.takeIf { !isLocked } }
	val showsOptions = isChoosingOptions && hasOptions && !isLocked
	val entry = if (open.any { it != null }) "list" else ButtonsGroup
	Dialog(title, onDismiss, Modifier.readFirst(confirmation.submission).setAside(showsOptions), width = 860, entry) { focus ->
		// Without options there is no row that says who asks.
		val by = menu.profile?.takeIf { !hasOptions }?.let { stringResource(R.string.crackflix_seerr_detail_request_by, it) }
		val terms = menu.terms?.takeIf { it != RequestTerms.AutoApproved }?.text
		RequestHeader(title, info, menu.facts, status, note = listOfNotNull(by, terms).joinToString(" · ").ifEmpty { null })
		SeasonsHeading(choice, Modifier.padding(top = 24.px, bottom = 12.px))
		val list = rememberFocusGroup("list", open)
		Column(Modifier.focusGroup(list, FocusLayout.Column) { it == Move.Down && focus.focus(ButtonsGroup) }) {
			SeasonList(choice, selected.mapTo(HashSet()) { it.id }, list, isLocked) { picked = it.toList() }
			if (hasOptions) {
				RowDivider(Modifier.padding(top = 10.px, bottom = 12.px))
				ListRow(
					label = stringResource(R.string.crackflix_seerr_detail_options),
					group = list,
					key = OptionsKey,
					icon = CrackflixIcons.SlidersHorizontal,
					value = when {
						menu.isLoaded -> menu.options.mapNotNull { it.second.value }.joinToString(" · ")
						else -> stringResource(R.string.crackflix_seerr_detail_option_loading)
					},
					enabled = !isLocked,
					hasMore = true,
				) { isChoosingOptions = true }
			}
		}
		RequestFooter(
			confirmation = confirmation,
			label = when {
				!choice.allowsPartial -> stringResource(R.string.crackflix_seerr_detail_request_all)
				selected.isEmpty() -> stringResource(R.string.crackflix_seerr_detail_request_seasons)
				else -> pluralStringResource(R.plurals.crackflix_seerr_detail_request_count, selected.size, selected.size)
			},
			isReady = menu.isLoaded && selected.isNotEmpty() && !choice.isOverLimit(selected.size),
			note = selectionNote(choice, selected),
			onExit = { it == Move.Up && focus.focus("list") },
			onDismiss = onDismiss,
		)
	}
	if (showsOptions) RequestOptionsSheet(menu, actions) { isChoosingOptions = false }
}

private const val OptionsKey = "options"

private fun SeasonChoice.isOverLimit(count: Int) = limit != null && count > limit

@Composable
private fun SeasonsHeading(choice: SeasonChoice, modifier: Modifier = Modifier) {
	val hint = if (choice.allowsPartial) R.string.crackflix_seerr_detail_toggle_hint else R.string.crackflix_seerr_detail_all_only
	Row(modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
		Kicker(stringResource(R.string.crackflix_seerr_detail_seasons))
		Kicker(stringResource(hint))
	}
}

/** Sums up what is selected, or says what keeps it from being requested. */
@Composable
private fun selectionNote(choice: SeasonChoice, selected: List<RequestSeason>): String {
	if (selected.isEmpty()) return stringResource(R.string.crackflix_seerr_detail_nothing_selected)
	if (choice.limit != null && choice.isOverLimit(selected.size)) {
		return pluralStringResource(R.plurals.crackflix_seerr_detail_over_limit, choice.limit, choice.limit)
	}
	val seasons = pluralStringResource(R.plurals.crackflix_seerr_detail_season_count, selected.size, selected.size)
	if (selected.any { it.episodeCount == null }) return stringResource(R.string.crackflix_seerr_detail_selection_seasons, seasons)
	val count = selected.sumOf { it.episodeCount ?: 0 }
	val episodes = pluralStringResource(R.plurals.crackflix_seerr_detail_episode_count, count, count)
	return stringResource(R.string.crackflix_seerr_detail_selection, seasons, episodes)
}

/** Where a series request goes and in what quality. Changes apply right away. */
@Composable
private fun RequestOptionsSheet(menu: RequestMenu, actions: SeerrTitleActions, onDismiss: () -> Unit) {
	val title = stringResource(R.string.crackflix_seerr_detail_options)
	val keys = menu.optionKeys
	val picking = rememberPicking(menu, isLocked = false)
	val entry = if (keys.any { it != null }) "list" else ButtonsGroup
	Dialog(title, onDismiss, Modifier.setAside(picking.value != null), entry = entry) { focus ->
		Text(title, rubik(600, 30, 1.1, -.014), Modifier.padding(bottom = 22.px))
		val list = rememberFocusGroup("list", keys)
		Column(Modifier.focusGroup(list, FocusLayout.Column) { it == Move.Down && focus.focus(ButtonsGroup) }) {
			RequestOptionRows(menu, list, isLocked = false, actions, onPick = { picking.value = it })
		}
		val buttons = rememberFocusGroup(ButtonsGroup, listOf("done"))
		DialogFooter(buttons, onExit = { it == Move.Up && focus.focus("list") }) {
			SecondaryButton(stringResource(R.string.crackflix_seerr_detail_done), buttons, "done", onPress = onDismiss)
		}
	}
	RequestOptionPicker(menu, picking, actions)
}
