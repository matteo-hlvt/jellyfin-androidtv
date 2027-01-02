package app.crackflix.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.ClockTime
import app.crackflix.tv.ui.component.IconButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.component.control
import app.crackflix.tv.ui.component.rememberCurrentTime
import app.crackflix.tv.ui.component.withGroundHalo
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusHalo
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * What is playing, in which quality, and the time. The back button is for touch and pointers: on a remote BACK does the same, so no
 * direction leads to it.
 */
@Composable
internal fun TopBar(state: PlayerState, actions: PlayerActions) {
	val colors = CrackflixTheme.colors
	Row(
		Modifier.fillMaxWidth().padding(start = 56.px, top = 44.px, end = 53.px).height(66.px),
		horizontalArrangement = Arrangement.spacedBy(26.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		val group = rememberFocusGroup("top", listOf("back"))
		IconButton(
			CrackflixIcons.ChevronLeft,
			stringResource(R.string.crackflix_player_back),
			group,
			"back",
			size = 56,
			radius = 14,
			iconSize = 24,
			onPress = actions.onLeave,
		)
		if (state.logo != null) LogoArtwork(state.logo, Modifier.size(238.px, 66.px)) {}
		Column(Modifier.weight(1f), Arrangement.spacedBy(6.px)) {
			Text(state.title, rubik(600, 24, 1.2).withGroundHalo())
			if (state.subtitle != null) Text(state.subtitle, mono(400, 15, 1, .08).withGroundHalo(), color = colors.ink(.62f))
		}
		Row(horizontalArrangement = Arrangement.spacedBy(8.px), verticalAlignment = Alignment.CenterVertically) {
			state.chips.forEach { chip ->
				TintedChip(chip.text, chip.tone, height = 34, padding = 12, radius = 9, style = rubik(500, 12.5), icon = chip.icon)
			}
			Box(Modifier.padding(start = 22.px)) { ClockTime(rememberCurrentTime(), scale = 44f / 56f) }
		}
	}
}

/** The panel along the bottom edge: scrubber, transport and the buttons for tracks and settings. */
@Composable
internal fun ControlBar(
	state: PlayerState,
	timeline: PlayerTimeline,
	actions: PlayerActions,
	controller: PlayerController,
	focus: ScreenFocus,
) {
	val transport = rememberFocusGroup(
		"transport",
		listOf(
			"previous".takeIf { state.hasPrevious },
			"back".takeIf { state.canSeek },
			"play",
			"forward".takeIf { state.canSeek },
			"next".takeIf { state.hasNext },
		),
		initialKey = "play",
	)
	val tools = rememberFocusGroup("tools", state.tools().map { it?.name })
	val scrubber = rememberFocusGroup("scrubber", listOf("thumb".takeIf { state.canSeek }))
	LaunchedEffect(controller.isVisible) {
		if (!controller.isVisible) return@LaunchedEffect
		transport.remember("play")
		if (focus.isOwner) transport.focus()
	}

	BarPanel {
		ScrubberRow(state, timeline, controller, scrubber, onExit = { it == Move.Down && transport.focus() })
		Row(
			Modifier.fillMaxWidth().padding(top = 22.px),
			horizontalArrangement = Arrangement.SpaceBetween,
			verticalAlignment = Alignment.CenterVertically,
		) {
			Transport(state, actions, controller, transport) { move ->
				when (move) {
					Move.Up -> scrubber.focus()
					Move.Right -> tools.focusFirst() || focus.focus("prompt")
					else -> false
				}
			}
			Tools(state, actions, controller, tools) { move ->
				when (move) {
					Move.Up -> scrubber.focus()
					Move.Left -> transport.focusLast()
					Move.Right -> focus.focus("prompt")
					else -> false
				}
			}
		}
	}
}

/** The scrubber alone, while seeking without the controls. */
@Composable
internal fun SeekBar(state: PlayerState, timeline: PlayerTimeline, controller: PlayerController) {
	BarPanel { ScrubberRow(state, timeline, controller) }
}

@Composable
private fun BarPanel(content: @Composable ColumnScope.() -> Unit) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(26.px)
	Column(
		Modifier
			.fillMaxWidth()
			.dropShadow(shape, cssShadow(y = 32, blur = 90, color = colors.shadow.copy(alpha = .55f)))
			.background(colors.ground(.72f), shape)
			.border(1.px, colors.lift(.1f), shape)
			.padding(horizontal = 37.px, vertical = 27.px),
		content = content,
	)
}

/** Turns an arrow around in right-to-left layouts, where time runs to the left. */
@Composable
internal fun Modifier.mirrored(): Modifier = if (LocalLayoutDirection.current == LayoutDirection.Rtl) scale(-1f, 1f) else this

internal fun FocusGroup.focusFirst(): Boolean = keys.firstNotNullOfOrNull { it }?.let(::focus) ?: false

internal fun FocusGroup.focusLast(): Boolean = keys.lastOrNull { it != null }?.let(::focus) ?: false

@Composable
private fun Transport(
	state: PlayerState,
	actions: PlayerActions,
	controller: PlayerController,
	group: FocusGroup,
	onExit: (Move) -> Boolean,
) {
	val back = (state.seekBack / 1_000).toInt()
	val forward = (state.seekForward / 1_000).toInt()
	Row(
		Modifier.focusGroup(group, FocusLayout.Row, onExit),
		horizontalArrangement = Arrangement.spacedBy(14.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		TransportButton(
			CrackflixIcons.SkipBack,
			stringResource(R.string.crackflix_player_previous),
			group,
			"previous",
			state.hasPrevious,
			actions.onPrevious,
		)
		TransportButton(
			CrackflixIcons.RotateCcw, pluralStringResource(R.plurals.crackflix_player_seek_back, back, back), group, "back", state.canSeek,
		) { controller.seekBy(-state.seekBack) }
		PlayPauseButton(state.isPaused, group, controller::togglePlayPause)
		TransportButton(
			CrackflixIcons.RotateCw,
			pluralStringResource(R.plurals.crackflix_player_seek_forward, forward, forward),
			group,
			"forward",
			state.canSeek,
		) { controller.seekBy(state.seekForward) }
		TransportButton(
			CrackflixIcons.SkipForward,
			stringResource(R.string.crackflix_player_next),
			group,
			"next",
			state.hasNext,
			actions.onNext,
		)
	}
}

@Composable
private fun TransportButton(
	icon: CrackflixIcon,
	description: String,
	group: FocusGroup,
	key: String,
	enabled: Boolean,
	onPress: () -> Unit,
) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key)
	val shape = RoundedCornerShape(14.px)
	Box(
		Modifier
			.size(56.px)
			.control(group, key, enabled, onPress)
			.semantics { contentDescription = description }
			.focusRing(rememberFocusTransition(focused && enabled), shape, 14.px)
			.background(colors.lift(if (!enabled) .04f else if (focused) .16f else .08f), shape),
		contentAlignment = Alignment.Center,
	) {
		Icon(
			icon,
			22.px,
			Modifier.mirrored(),
			tint = colors.ink(if (!enabled) .22f else if (focused) 1f else .8f),
		)
	}
}

@Composable
private fun PlayPauseButton(isPaused: Boolean, group: FocusGroup, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused("play")
	val shape = RoundedCornerShape(20.px)
	val description = stringResource(if (isPaused) R.string.crackflix_player_play else R.string.crackflix_player_pause)
	Box(
		Modifier
			.size(72.px)
			.control(group, "play", enabled = true, onPress)
			.semantics { contentDescription = description }
			.focusHalo(rememberFocusTransition(focused), shape, 20.px)
			.background(colors.solid, shape),
		contentAlignment = Alignment.Center,
	) {
		Icon(
			if (isPaused) CrackflixIcons.Play else CrackflixIcons.Pause, 28.px, tint = colors.onSolid, strokeWidth = 2.2f, filled = true,
		)
	}
}

/** The buttons at the end of the bar. */
private enum class Tool { Subtitles, Audio, Stats, Settings }

/** The tools this playback has something to offer for. */
private fun PlayerState.tools(): List<Tool?> = Tool.entries.map { tool ->
	tool.takeIf {
		when (tool) {
			Tool.Subtitles -> setting(PlayerSetting.Subtitles) != null
			Tool.Audio -> setting(PlayerSetting.Audio) != null
			Tool.Stats -> setting(PlayerSetting.Stats) != null
			Tool.Settings -> settings.any { it.enabled }
		}
	}
}

@Composable
private fun Tools(
	state: PlayerState,
	actions: PlayerActions,
	controller: PlayerController,
	group: FocusGroup,
	onExit: (Move) -> Boolean,
) {
	Row(
		Modifier.focusGroup(group, FocusLayout.Row, onExit),
		horizontalArrangement = Arrangement.spacedBy(10.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		@Composable
		fun Tool(tool: Tool, setting: PlayerSetting?, active: ChipTone? = null, onPress: () -> Unit) = IconButton(
			setting?.icon ?: CrackflixIcons.SlidersHorizontal,
			stringResource(setting?.label ?: R.string.crackflix_player_settings),
			group,
			tool.name,
			active = active,
			size = 52,
			radius = 13,
			iconSize = 20,
			onPress = onPress,
		)
		state.tools().forEach { tool ->
			when (tool) {
				Tool.Subtitles -> Tool(tool, PlayerSetting.Subtitles) { controller.openChoices(PlayerSetting.Subtitles) }
				Tool.Audio -> Tool(tool, PlayerSetting.Audio) { controller.openChoices(PlayerSetting.Audio) }
				Tool.Stats -> {
					val isOn = state.stats != null
					Tool(tool, PlayerSetting.Stats, ChipTone.Violet.takeIf { isOn }) { actions.onToggle(PlayerSetting.Stats, !isOn) }
				}
				Tool.Settings -> Tool(tool, null, onPress = controller::openSettings)
				null -> Unit
			}
		}
	}
}
