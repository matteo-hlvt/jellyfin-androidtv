package app.crackflix.tv.ui.shell

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalLayoutDirection
import app.crackflix.tv.ui.component.Clock
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.focus.FocusLayer
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.logical
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.theme.CrackflixMotion
import app.crackflix.tv.ui.theme.px

/** The parts of the frame a page can change while it is shown. */
@Stable
class ShellState {
	/** Slides the clock away together with a collapsed page header. */
	var isClockVisible by mutableStateOf(true)
}

val LocalShellState = staticCompositionLocalOf { ShellState() }

/** Hides the clock for as long as [hidden] holds and this stays in the composition. */
@Composable
fun HideClock(hidden: Boolean) {
	val shell = LocalShellState.current
	DisposableEffect(shell, hidden) {
		shell.isClockVisible = !hidden
		onDispose { shell.isClockVisible = true }
	}
}

/**
 * The frame around every signed-in page: the rail on the left, the clock in the top right corner and [content] behind them,
 * across the full width of the screen.
 *
 * @param isRoot whether the page was opened from the rail. On such pages BACK moves focus to the rail, from there to Home, and on
 * Home it is left to the system.
 * @param onSelect opens the page as focus moves along the rail. The profile picker requires an explicit press.
 */
@Composable
fun CrackflixShell(
	selected: RailDestination?,
	profile: ProfileBadge,
	isRoot: Boolean,
	onSelect: (RailDestination) -> Unit,
	modifier: Modifier = Modifier,
	content: @Composable BoxScope.() -> Unit,
) {
	CrackflixWindow(modifier) {
		val host = LocalFocusHost.current
		val direction = LocalLayoutDirection.current
		val shell = remember { ShellState() }
		val railFocus = rememberScreenFocus("rail")
		SideEffect { host.focusRail = railFocus::restore }

		// Lower priority than anything a page registers, such as closing a panel.
		BackHandler(enabled = isRoot && !railFocus.isOwner) { host.focusRail() }
		BackHandler(enabled = isRoot && railFocus.isOwner && selected != RailDestination.Home) { onSelect(RailDestination.Home) }
		LaunchedEffect(selected) { if (railFocus.isOwner) railFocus.restore() }

		CompositionLocalProvider(LocalShellState provides shell) {
			Box(Modifier.fillMaxSize(), content = content)
		}

		FocusScreen(railFocus, Modifier.width(RailWidth.px), FocusLayer.Rail) {
			val rail = rememberFocusGroup("rail", RailKeys, homeKey = selected?.name ?: RailDestination.Home.name)
			LaunchedEffect(rail.focusedKey) {
				val destination = rail.focusedKey?.let(RailDestination::valueOf) ?: return@LaunchedEffect
				// Keep ownership while changing the page. Merely passing the avatar must never sign out.
				if (railFocus.isOwner && destination != RailDestination.Profile && destination != selected) onSelect(destination)
			}
			Rail(
				selected = selected,
				profile = profile,
				group = rail,
				onSelect = { destination ->
					if (destination == selected && isRoot) {
						host.focusPage()
					} else {
						host.release()
						onSelect(destination)
					}
				},
				onExit = { move ->
					when (move.logical(direction)) {
						Move.Right -> host.focusPage()
						Move.Up -> rail.focus(RailKeys.last())
						Move.Down -> rail.focus(RailKeys.first())
						Move.Left -> false
					}
				},
			)
		}

		val clock by animateFloatAsState(if (shell.isClockVisible) 1f else 0f, tween(CrackflixMotion.HeaderCollapse), label = "clock")
		Clock(
			Modifier.graphicsLayer {
				alpha = clock
				translationY = -(1f - clock) * 120.px.toPx()
			},
		)
	}
}

private val RailKeys = RailDestination.entries.map { it.name }
