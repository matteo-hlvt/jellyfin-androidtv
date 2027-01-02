package app.crackflix.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.ListRow
import app.crackflix.tv.ui.component.ListRowSize
import app.crackflix.tv.ui.component.OptionList
import app.crackflix.tv.ui.component.RowDivider
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.icon
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayer
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * The settings of this playback at the right, and the lists they open in the same place. It takes every key while it is open.
 * Leaving a list returns to the setting that opened it.
 */
@Composable
internal fun BoxScope.SettingsPanel(state: PlayerState, actions: PlayerActions, controller: PlayerController) {
	val focus = rememberScreenFocus("choices", "settings")
	val rows = state.settings.sortedBy { it.setting }
	// An offer below the panel stays visible, so the panel ends above it.
	val height = if (controller.prompt != null) 526 else 700
	val open = controller.openChoices
	var opened by remember { mutableStateOf(open) }
	LaunchedEffect(open) {
		if (open != null) opened = open
		focus.focus(if (open != null) "choices" else "settings")
	}
	DisposableEffect(open) {
		onDispose { if (open != null) actions.onCloseChoices(open) }
	}

	FocusScreen(focus, layer = FocusLayer.Overlay) {
		val choices = open?.let(state::setting)?.control as? SettingControl.Choices
		if (open != null && choices != null) {
			PanelFrame(stringResource(open.label), isNested = controller.isSettingsOpen) {
				ChoiceList(open, choices, rows = (height - FrameHeight) / ChoicePitch, actions) { option ->
					actions.onChoose(open, option)
					when (open) {
						// A place to go to.
						PlayerSetting.Chapters -> controller.closePanels()
						// Takes a while and can fail, which the list shows. Playback starts anew when it is done, and that closes the panel.
						PlayerSetting.SubtitleDownload -> Unit
						else -> controller.closePanel()
					}
				}
			}
		} else {
			PanelFrame(stringResource(R.string.crackflix_player_settings)) {
				val group = rememberFocusGroup(
					"settings",
					rows.map { row -> row.setting.name.takeIf { row.enabled } },
					initialKey = opened?.name,
				)
				SettingList(rows, group, height - FrameHeight, actions, controller)
			}
		}
	}
}

/** Height of the frame around the rows of a panel. */
private const val FrameHeight = 76

/** From one choice to the next. */
private const val ChoicePitch = 61

@Composable
private fun BoxScope.PanelFrame(title: String, isNested: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(20.px)
	Column(
		Modifier
			.align(Alignment.TopEnd)
			.padding(top = 150.px, end = 56.px)
			.width(476.px)
			.semantics { paneTitle = title }
			.dropShadow(shape, cssShadow(y = 30, blur = 80, color = colors.shadow.copy(alpha = .6f)))
			.background(colors.modal.copy(alpha = .88f), shape)
			.border(1.px, colors.lift(.1f), shape)
			.padding(start = 23.px, top = 23.px, end = 23.px, bottom = 17.px),
	) {
		Row(
			Modifier.padding(bottom = 14.px).height(11.px),
			horizontalArrangement = Arrangement.spacedBy(8.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			if (isNested) Icon(CrackflixIcons.ChevronLeft, 14.px, tint = colors.ink(.45f))
			Kicker(title, Modifier.semantics { heading() }, size = 10.5)
		}
		content()
	}
}

/** Settings from this one on are set apart by a line: they do something instead of holding a value. */
private val FirstAction = PlayerSetting.SubtitleDownload

private fun startsActions(rows: List<PlayerSettingRow>, index: Int) =
	index > 0 && rows[index].setting >= FirstAction && rows[index - 1].setting < FirstAction

private val PlayerSettingRow.height: Int
	get() = when (setting) {
		PlayerSetting.SubtitleDownload -> 58
		PlayerSetting.Stats -> 76
		else -> 56
	}

private const val RowGap = 6
private const val DividerHeight = 21

@Composable
private fun SettingList(
	rows: List<PlayerSettingRow>,
	group: FocusGroup,
	height: Int,
	actions: PlayerActions,
	controller: PlayerController,
) {
	val density = LocalDensity.current
	val state = rememberLazyListState()
	fun startOf(index: Int): Int = (0 until index).sumOf { rows[it].height + RowGap + if (startsActions(rows, it)) DividerHeight else 0 }
	val scroller = rememberPivotScroller(state) { index -> with(density) { startOf(index).px.toPx() } }
	SideEffect {
		group.onReveal = { index ->
			with(density) { scroller.scrollTo((startOf(index) - height / 2).coerceAtLeast(0).px.toPx(), height.px.toPx()) }
		}
	}
	LazyColumn(
		state = state,
		modifier = Modifier.fillMaxWidth().heightIn(max = height.px).focusGroup(group, FocusLayout.Column),
		// Room for the focus ring, which the list would clip otherwise.
		contentPadding = PaddingValues(vertical = 4.px),
		verticalArrangement = Arrangement.spacedBy(RowGap.px),
		userScrollEnabled = false,
	) {
		items(rows, key = { it.setting }) { row ->
			Column {
				if (startsActions(rows, rows.indexOf(row))) RowDivider(Modifier.padding(top = 6.px, bottom = 14.px))
				SettingRow(row, group, actions, controller)
			}
		}
	}
}

@Composable
private fun SettingRow(row: PlayerSettingRow, group: FocusGroup, actions: PlayerActions, controller: PlayerController) {
	val setting = row.setting
	val control = row.control
	ListRow(
		label = stringResource(setting.label),
		group = group,
		key = setting.name,
		modifier = Modifier.height(row.height.px),
		size = ListRowSize.Compact,
		icon = setting.icon,
		detail = setting.detail?.let { stringResource(it) },
		value = row.value.takeIf { control !is SettingControl.Stepper },
		enabled = row.enabled,
		hasMore = control is SettingControl.Choices,
		isAccented = setting == PlayerSetting.SubtitleDownload && row.enabled,
		stateText = row.value.takeIf { control is SettingControl.Stepper },
		toggled = (control as? SettingControl.Switch)?.checked,
		onStep = (control as? SettingControl.Stepper)?.let { stepper ->
			{ step ->
				if (if (step < 0) stepper.canDecrease else stepper.canIncrease) actions.onStep(setting, step)
				true
			}
		},
		trailing = (control as? SettingControl.Stepper)?.let { stepper -> { StepperValue(row.value, stepper, row.enabled) } },
	) {
		when (control) {
			is SettingControl.Choices -> controller.openChoices(setting)
			is SettingControl.Stepper -> actions.onReset(setting)
			is SettingControl.Switch -> actions.onToggle(setting, !control.checked)
		}
	}
}

/** The value between two chevrons, which show that Left and Right change it. */
@Composable
private fun StepperValue(value: String?, stepper: SettingControl.Stepper, enabled: Boolean) {
	val colors = CrackflixTheme.colors
	@Composable
	fun Step(isForward: Boolean, isPossible: Boolean) = Icon(
		if (isForward) CrackflixIcons.ChevronRight else CrackflixIcons.ChevronLeft,
		17.px,
		tint = colors.ink(if (enabled && isPossible) .5f else .15f),
	)
	Row(horizontalArrangement = Arrangement.spacedBy(9.px), verticalAlignment = Alignment.CenterVertically) {
		Step(isForward = false, stepper.canDecrease)
		if (value != null) Text(value, rubik(400, 14), color = colors.ink(if (enabled) .55f else .22f))
		Step(isForward = true, stepper.canIncrease)
	}
}

@Composable
private fun ChoiceList(
	setting: PlayerSetting,
	choices: SettingControl.Choices,
	rows: Int,
	actions: PlayerActions,
	onSelect: (String) -> Unit,
) {
	val notice = choices.notice
		?: Notice(NoticeKind.NoResults, stringResource(R.string.crackflix_player_choices_empty)).takeIf { choices.options.isEmpty() }
	when {
		choices.isLoading -> LoadingRows(stringResource(R.string.crackflix_player_choices_loading, stringResource(setting.label)))
		notice != null -> PanelNotice(notice) { actions.onOpenChoices(setting) }
		else -> {
			val group = rememberFocusGroup(
				"choices",
				choices.options.map { option -> option.id.takeIf { option.enabled } },
				initialKey = choices.selected,
			)
			OptionList(
				choices.options,
				group,
				setOfNotNull(choices.selected),
				size = ListRowSize.Compact,
				visibleRows = rows,
				onSelect = onSelect,
			)
		}
	}
}

@Composable
private fun LoadingRows(description: String) {
	val colors = CrackflixTheme.colors
	Column(
		Modifier.fillMaxWidth().padding(vertical = 4.px).semantics { contentDescription = description },
		Arrangement.spacedBy(5.px),
	) {
		repeat(4) { index ->
			Box(Modifier.fillMaxWidth().height(56.px).padding(horizontal = 16.px), contentAlignment = Alignment.CenterStart) {
				Box(Modifier.width((240 - 30 * index).px).height(14.px).background(colors.lift(.08f), RoundedCornerShape(7.px)))
			}
		}
	}
}

/** Takes the place of the choices when they could not be loaded or there are none. */
@Composable
private fun PanelNotice(notice: Notice, onAction: () -> Unit) {
	val colors = CrackflixTheme.colors
	Column(Modifier.fillMaxWidth().padding(start = 16.px, top = 14.px, end = 16.px, bottom = 18.px)) {
		Icon(notice.kind.icon, 26.px, tint = colors.ink(.55f))
		Text(notice.title, rubik(500, 19, 1.3), Modifier.padding(top = 16.px), maxLines = 2)
		if (notice.message != null) {
			Text(notice.message, rubik(400, 15, 1.5), Modifier.padding(top = 8.px), color = colors.ink(.6f), maxLines = 4)
		}
		if (notice.action != null) {
			val group = rememberFocusGroup("choices", listOf("retry"))
			Row(Modifier.padding(top = 20.px).focusGroup(group, FocusLayout.Row)) {
				SecondaryButton(notice.action, group, "retry", size = ButtonSize.Small, onPress = onAction)
			}
		}
	}
}
