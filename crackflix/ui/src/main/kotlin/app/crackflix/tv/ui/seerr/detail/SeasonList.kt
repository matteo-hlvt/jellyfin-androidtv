package app.crackflix.tv.ui.seerr.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.RowDivider
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.valueKeys
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Focus keys of a [SeasonList]. A season that cannot be requested is skipped. */
internal fun seasonKeys(choice: SeasonChoice): List<String?> {
	if (!choice.allowsPartial) return listOf(null)
	val seasons = choice.seasons.map { season -> season.id.takeIf { season.isRequestable } }
	return listOf(AllKey.takeIf { seasons.any { it != null } }) + seasons
}

private const val AllKey = "all"

/**
 * Every season with its state, below a row that stands for all of them. Select turns a season on or off, Right turns it on and Left
 * turns it off. Long lists scroll on their own, so the rest of the dialog stays in view.
 *
 * @param selected ids of the seasons to request.
 * @param group has the keys of [seasonKeys] first. The container belongs to the caller.
 */
@Composable
internal fun SeasonList(
	choice: SeasonChoice,
	selected: Set<String>,
	group: FocusGroup,
	isLocked: Boolean,
	onSelect: (Set<String>) -> Unit,
) {
	val requestable = choice.seasons.filter { it.isRequestable }
	val all = requestable.mapTo(LinkedHashSet()) { it.id }
	SeasonRow(
		id = AllKey,
		label = stringResource(R.string.crackflix_seerr_detail_all_seasons),
		detail = if (choice.allowsPartial) stringResource(R.string.crackflix_seerr_detail_selected_count, selected.size, all.size) else null,
		mark = when {
			all.isEmpty() || !choice.allowsPartial -> SeasonMark.Locked(ChipTone.Neutral)
			selected.isEmpty() -> SeasonMark.Off
			selected.size == all.size -> SeasonMark.On
			else -> SeasonMark.Mixed
		},
		chip = if (selected.isNotEmpty() && selected.size < all.size) {
			stringResource(R.string.crackflix_seerr_detail_mixed) to ChipTone.Neutral
		} else {
			null
		},
		group = group,
		isLocked = isLocked,
	) { on -> onSelect(if (on) all else emptySet()) }
	if (!choice.allowsPartial || choice.seasons.isEmpty()) return

	RowDivider(Modifier.padding(top = 9.px, bottom = 6.px))
	val density = LocalDensity.current
	val state = rememberLazyListState()
	fun startOf(index: Int) = with(density) { (index * RowPitch).px.toPx() }
	val scroller = rememberPivotScroller(state, ::startOf)
	SideEffect {
		group.onReveal = { index ->
			val season = index - 1
			// Rows that focus skips would stay out of sight below the last one it can reach.
			val isLast = choice.seasons.drop(season + 1).none { it.isRequestable }
			val top = if (isLast) season else (season - PivotRow).coerceAtLeast(0)
			if (season < choice.seasons.size) scroller.scrollTo(startOf(top), startOf(VisibleRows))
		}
	}
	LazyColumn(
		state = state,
		// The padding leaves room for the focus ring, which the list would clip otherwise.
		modifier = Modifier.fillMaxWidth().heightIn(max = (VisibleRows * RowPitch + 3).px),
		contentPadding = PaddingValues(vertical = 4.px),
		verticalArrangement = Arrangement.spacedBy(5.px),
		userScrollEnabled = false,
	) {
		items(choice.seasons, key = { it.id }) { season ->
			SeasonRow(
				id = season.id,
				label = season.label,
				detail = season.detail(),
				mark = when {
					season.isRequestable -> if (season.id in selected) SeasonMark.On else SeasonMark.Off
					season.status.isTakenCareOf -> SeasonMark.Locked(season.status.tone)
					else -> SeasonMark.Blocked
				},
				chip = season.status.label() to season.status.tone,
				group = group,
				isLocked = isLocked,
			) { on -> onSelect(if (on) selected + season.id else selected - season.id) }
		}
	}
}

private const val RowPitch = 75
private const val VisibleRows = 5

/** Seasons above the focused one that stay in view while the list scrolls. */
private const val PivotRow = 2

/** What the box in front of a season shows. */
private sealed interface SeasonMark {
	data object On : SeasonMark

	data object Off : SeasonMark

	data object Mixed : SeasonMark

	/** Taken care of, and not up for discussion. */
	data class Locked(val tone: ChipTone) : SeasonMark

	/** Cannot be requested. */
	data object Blocked : SeasonMark

	val state: ToggleableState?
		get() = when (this) {
			On -> ToggleableState.On
			Off -> ToggleableState.Off
			Mixed -> ToggleableState.Indeterminate
			is Locked, Blocked -> null
		}
}

@Composable
private fun SeasonRow(
	id: String,
	label: String,
	detail: String?,
	mark: SeasonMark,
	chip: Pair<String, ChipTone>?,
	group: FocusGroup,
	isLocked: Boolean,
	onChange: (Boolean) -> Unit,
) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(id)
	val shape = RoundedCornerShape(13.px)
	val toggle = mark.state
	val isOn = toggle == ToggleableState.On
	Row(
		Modifier
			.fillMaxWidth()
			.height(70.px)
			.alpha(if (isLocked) .5f else 1f)
			.then(
				if (toggle != null && !isLocked) {
					Modifier
						.valueKeys { step ->
							val on = step > 0
							if (toggle != ToggleableState(on)) onChange(on)
							true
						}
						.focusItem(group, id)
						.pressable(role = Role.Checkbox) { onChange(!isOn) }
				} else {
					Modifier
				},
			)
			.semantics(mergeDescendants = true) { if (toggle != null) toggleableState = toggle }
			.focusRing(rememberFocusTransition(focused), shape, 13.px)
			.then(if (focused) Modifier.background(colors.ink(.1f), shape).border(1.px, colors.lift(.14f), shape) else Modifier)
			.padding(horizontal = 18.px),
		horizontalArrangement = Arrangement.spacedBy(16.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		MarkBox(mark)
		val isBright = focused || isOn || toggle == ToggleableState.Indeterminate
		Text(
			label,
			rubik(if (isBright) 500 else 400, 18, 1.1),
			Modifier.widthIn(min = 150.px, max = 300.px),
			color = colors.ink(if (isBright) 1f else .55f),
		)
		Text(detail?.uppercase().orEmpty(), mono(400, 14, 1, .06), Modifier.weight(1f), color = colors.ink(.42f))
		if (chip != null) TintedChip(chip.first.uppercase(), chip.second, height = 30, padding = 11, radius = 9, style = rubik(500, 12))
	}
}

@Composable
private fun MarkBox(mark: SeasonMark) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(9.px)
	val look = when (mark) {
		SeasonMark.On -> Modifier.background(colors.solid, shape)
		SeasonMark.Off -> Modifier.background(colors.lift(.04f), shape).border(2.px, colors.lift(.24f), shape)
		SeasonMark.Mixed -> Modifier.background(colors.ink(.16f), shape).border(1.px, colors.lift(.26f), shape)
		is SeasonMark.Locked -> colors.chip(mark.tone).let { Modifier.background(it.fill, shape).border(1.px, it.border, shape) }
		SeasonMark.Blocked -> Modifier.border(1.px, colors.lift(.1f), shape)
	}
	Box(Modifier.size(30.px).then(look), contentAlignment = Alignment.Center) {
		when (mark) {
			SeasonMark.On -> Icon(CrackflixIcons.Check, 18.px, tint = colors.onSolid, strokeWidth = 3f)
			SeasonMark.Mixed -> Box(Modifier.size(13.px, 3.px).background(colors.solid, RoundedCornerShape(2.px)))
			is SeasonMark.Locked -> Icon(CrackflixIcons.Check, 17.px, tint = colors.chip(mark.tone).text, strokeWidth = 2.8f)
			SeasonMark.Off, SeasonMark.Blocked -> Unit
		}
	}
}

@Composable
private fun RequestSeason.detail(): String? {
	val episodes = episodeCount?.let { pluralStringResource(R.plurals.crackflix_seerr_detail_episode_count, it, it) }
	val missing = (status as? SeasonStatus.Missing)?.let { stringResource(R.string.crackflix_seerr_detail_season_missing, it.count) }
	return listOfNotNull(episodes, missing).joinToString(" · ").ifEmpty { null }
}

/** Whether the season is there or on its way. */
private val SeasonStatus.isTakenCareOf: Boolean
	get() = when (this) {
		SeasonStatus.InLibrary, is SeasonStatus.Missing, SeasonStatus.Partial, SeasonStatus.Requested, SeasonStatus.Downloading -> true
		SeasonStatus.Failed, SeasonStatus.Unknown, SeasonStatus.NotRequested, is SeasonStatus.Airs -> false
	}

private val SeasonStatus.tone: ChipTone
	get() = when (this) {
		SeasonStatus.InLibrary -> ChipTone.Green
		is SeasonStatus.Missing, SeasonStatus.Partial, SeasonStatus.Requested -> ChipTone.Amber
		SeasonStatus.Downloading, is SeasonStatus.Airs -> ChipTone.Cyan
		SeasonStatus.Failed -> ChipTone.Red
		SeasonStatus.Unknown, SeasonStatus.NotRequested -> ChipTone.Neutral
	}

@Composable
private fun SeasonStatus.label(): String = when (this) {
	SeasonStatus.InLibrary -> stringResource(R.string.crackflix_seerr_detail_season_library)
	is SeasonStatus.Missing -> stringResource(R.string.crackflix_seerr_detail_season_missing, count)
	SeasonStatus.Partial -> stringResource(R.string.crackflix_seerr_detail_status_partial)
	SeasonStatus.Failed -> stringResource(R.string.crackflix_seerr_detail_status_failed)
	SeasonStatus.Unknown -> stringResource(R.string.crackflix_seerr_detail_status_unknown)
	SeasonStatus.Requested -> stringResource(R.string.crackflix_seerr_detail_status_requested)
	SeasonStatus.Downloading -> stringResource(R.string.crackflix_seerr_detail_status_downloading)
	SeasonStatus.NotRequested -> stringResource(R.string.crackflix_seerr_detail_season_new)
	is SeasonStatus.Airs -> stringResource(R.string.crackflix_seerr_detail_season_airs, date)
}
