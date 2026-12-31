package app.crackflix.tv.ui.seerr.browse

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.browse.BrowseActions
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.ListSheet
import app.crackflix.tv.ui.browse.entry
import app.crackflix.tv.ui.browse.noticeFor
import app.crackflix.tv.ui.browse.orderKey
import app.crackflix.tv.ui.browse.reflectionOf
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.AmbientLight
import app.crackflix.tv.ui.component.BottomFade
import app.crackflix.tv.ui.component.BrowseScope
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.CollapsedFade
import app.crackflix.tv.ui.component.GridPlacement
import app.crackflix.tv.ui.component.LegendLine
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.Pill
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.component.Toolbar
import app.crackflix.tv.ui.component.focusKeys
import app.crackflix.tv.ui.component.rememberHeaderState
import app.crackflix.tv.ui.detail.PersonFact
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.shell.HideClock
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px

/** Everything the Seerr page of an actor or crew member shows. */
@Immutable
data class SeerrPersonState(
	val breadcrumb: List<String>,
	val name: String,
	val portrait: Art? = null,
	/** The line below the name: "Actor", "38 in library", "219 on TMDB". */
	val summary: List<String> = emptyList(),
	/** Up to four facts in the panel: birth date, birthplace, department and best known titles. */
	val facts: List<PersonFact> = emptyList(),
	val biography: String? = null,
	/** The titles they worked on, as items: one entry per title, null while it has not loaded. */
	val credits: BrowseListing = BrowseListing(),
)

/** An actor or crew member with everything they worked on, in the library or not. Focus starts on the first title. */
@Composable
fun SeerrPersonScreen(state: SeerrPersonState, actions: BrowseActions, modifier: Modifier = Modifier) {
	val focus = rememberScreenFocus("content")
	val host = LocalFocusHost.current
	val header = rememberHeaderState()
	val scope = BrowseScope(focus, header)
	val content = state.credits.content
	val notice = creditsNotice(state)

	var focusedKey by rememberSaveable { mutableStateOf<String?>(null) }
	// Read in lambdas only, so a focus move does not compose the whole page again.
	val entry by remember(content) { derivedStateOf { content.entry(focusedKey) } }
	var openSheet by rememberSaveable { mutableStateOf<String?>(null) }

	HideClock(header.isCollapsed)
	FocusScreen(
		focus = focus,
		modifier = modifier,
		// Reached only while there is no title to focus.
		onMove = { move ->
			when (move) {
				Move.Up, Move.Down -> !focus.hasActiveItem && focus.focus("toolbar")
				Move.Left -> !focus.hasActiveItem && host.focusRail()
				Move.Right -> false
			}
		},
	) {
		AmbientLight(PersonAmbient, art = entry?.card?.art)
		if (notice == null) {
			val columns = CrackflixTheme.appearance.postersPerRow
			val placement = GridPlacement.posters(columns).copy(start = PageStart, top = 456, keyline = 456, clipTop = 438)
			TitleGrid(content, state.credits.orderKey, placement, Cards.posters(columns), scope, actions, onFocus = { focusedKey = it })
		} else {
			NoticePanel(notice, Modifier.padding(start = RailWidth.px, top = 340.px), onExit = scope::leave) {
				val filter = state.credits.filter
				if (notice.kind == NoticeKind.NoResults && filter != null) actions.onFilter(filter.cleared()) else actions.onRetry()
			}
		}
		CollapsedFade(header)
		Box(
			Modifier.fillMaxSize().graphicsLayer {
				val fraction = header.fraction()
				alpha = 1f - fraction
				translationY = -fraction * 120.px.toPx()
			},
		) {
			SeerrPersonHeader(state)
			val toolbar = seerrToolbar(state.credits)
			if (toolbar.isNotEmpty()) {
				val group = rememberFocusGroup("toolbar", toolbar.focusKeys())
				Toolbar(toolbar, group, { openSheet = it }, Modifier.align(Alignment.TopEnd).padding(end = 56.px, top = 274.px)) { move ->
					move == Move.Down && focus.focus("content")
				}
			}
		}
		if (notice == null) {
			Pill(
				{ entry?.card?.let { state.credits.reflectionOf(it) } },
				header,
				Modifier.fillMaxWidth().padding(start = PageStart.px, end = 56.px),
				top = 350,
			)
		}
		BottomFade()
		if (notice == null) {
			entry?.let { LegendLine("", position = stringResource(R.string.crackflix_seerr_browse_credits, it.index + 1, it.total)) }
		}
	}
	ListSheet(openSheet, state.credits, actions, onDismiss = { openSheet = null })
}

@Composable
private fun creditsNotice(state: SeerrPersonState): Notice? {
	if (state.credits.content == BrowseContent.Offline) return offlineNotice()
	val empty = Notice(
		NoticeKind.Empty,
		stringResource(R.string.crackflix_seerr_browse_no_credits, state.name),
		action = stringResource(R.string.crackflix_seerr_browse_refresh),
	)
	return noticeFor(state.credits.content, isFiltered = (state.credits.filter?.activeCount ?: 0) > 0, empty = empty)
}

private const val PageStart = 164
private val PersonAmbient = Ambient(CrackflixPalette.Violet, .1f, x = 930, y = -10, radius = 506)
