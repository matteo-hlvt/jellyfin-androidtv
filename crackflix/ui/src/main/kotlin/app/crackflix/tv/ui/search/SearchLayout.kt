package app.crackflix.tv.ui.search

import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.LocalFocusHost
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.ScreenFocus
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** The keyboard is where a search page starts. It has the id [BrowsePage][app.crackflix.tv.ui.component.BrowsePage] moves to. */
internal const val KeysRegion = "content"
internal const val ResultsRegion = "results"
internal const val VoiceRegion = "voice"
internal const val RecentRegion = "recent"
internal const val ClearRecentRegion = "clear-recent"

/** What differs between searching the library and searching with Seerr. Measures are design pixels from the top of the page. */
@Immutable
internal data class SearchLook(
	val fieldTop: Int,
	val keyHeight: Int,
	val results: ResultsPlacement,
	/** Without room below the keyboard, the key legend goes below the results, as long as they leave its place free. */
	val isLegendBelowKeys: Boolean,
	@param:StringRes val hint: Int,
	@param:StringRes val offlineTitle: Int,
	@param:StringRes val offlineMessage: Int,
)

/**
 * The parts both search pages share: field, recent searches and keyboard on the left, results on the right.
 *
 * @param keys focus group of the keyboard, created with [SearchKey.focusKeys].
 * @param onLeaveUp called when focus moves up from the topmost control. Returns false where the page has nothing above it.
 */
@Composable
internal fun BoxScope.SearchLayout(
	state: SearchState,
	actions: SearchActions,
	look: SearchLook,
	editor: QueryEditor,
	focus: ScreenFocus,
	keys: FocusGroup,
	resultsScroll: LazyListState = rememberLazyListState(),
	onLeaveUp: () -> Boolean = { false },
) {
	val host = LocalFocusHost.current
	val isRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
	fun leaveSideways(move: Move): Boolean = when (move) {
		if (isRtl) Move.Right else Move.Left -> host.focusRail()
		if (isRtl) Move.Left else Move.Right -> focus.focus(ResultsRegion)
		else -> false
	}
	fun leaveUpFromRecent() = focus.focus(VoiceRegion) || onLeaveUp()

	BackHandler(enabled = focus.isActive(ResultsRegion) && focus.isOwner) { focus.focus(KeysRegion) }
	BackHandler(enabled = keys.hasFocus && editor.text.isNotEmpty()) {
		// With the caret at the very start there is nothing before it. Deleting forward keeps BACK from getting stuck there.
		if (editor.caret > 0) editor.delete() else editor.deleteForward()
	}
	BackHandler(enabled = state.voice == VoiceSearch.Listening && focus.isOwner, onBack = actions.onVoice)

	Results(state, actions, look, editor, resultsScroll, isTyping = remember(keys) { { keys.hasFocus } }) { move ->
		when (move) {
			if (isRtl) Move.Right else Move.Left -> focus.focus(KeysRegion)
			Move.Up -> onLeaveUp()
			else -> false
		}
	}

	Box(Modifier.padding(start = 144.px, top = look.fieldTop.px).width(KeyGridWidth.px)) {
		SearchField(editor, stringResource(look.hint), state.isSearching) {
			if (state.voice != VoiceSearch.Unavailable) {
				VoicePill(state.voice == VoiceSearch.Listening, actions.onVoice) { move ->
					when (move) {
						Move.Up -> onLeaveUp()
						Move.Down -> focus.focusNearest(RecentRegion) || focus.focus(KeysRegion)
						else -> leaveSideways(move)
					}
				}
			}
		}
		if (state.recent.isNotEmpty()) {
			val recent = remember(state.recent) { state.recent.distinct() }
			RecentHeading(Modifier.padding(top = 118.px))
			ClearRecentButton(actions.onClearRecent, Modifier.align(Alignment.TopEnd).padding(top = 118.px)) { move ->
				when (move) {
					Move.Up -> leaveUpFromRecent()
					Move.Down -> focus.focus(KeysRegion)
					if (isRtl) Move.Right else Move.Left -> focus.focus(RecentRegion)
					else -> leaveSideways(move)
				}
			}
			RecentChips(recent, rememberFocusGroup(RecentRegion, recent), Modifier.padding(top = 139.px), editor::replace) { move ->
				when (move) {
					Move.Up -> leaveUpFromRecent()
					Move.Down -> focus.focus(KeysRegion)
					if (isRtl) Move.Left else Move.Right -> focus.focus(ClearRecentRegion)
					else -> leaveSideways(move)
				}
			}
		}
		// The keyboard keeps its place without recent searches, so it never moves under the thumb.
		KeyGrid(editor, keys, look.keyHeight, Modifier.padding(top = 223.px)) { move ->
			when (move) {
				Move.Up -> focus.focusNearest(RecentRegion) || leaveUpFromRecent()
				else -> leaveSideways(move)
			}
		}
		if (look.isLegendBelowKeys) KeyLegend(Modifier.padding(top = (223 + keyGridHeight(look.keyHeight) + 26).px))
	}
}

/** The right side of the page. */
@Composable
private fun Results(
	state: SearchState,
	actions: SearchActions,
	look: SearchLook,
	editor: QueryEditor,
	scroll: LazyListState,
	isTyping: () -> Boolean,
	onExit: (Move) -> Boolean,
) {
	val content = state.content
	val isBlank = editor.text.isBlank()
	val notice = when (content) {
		SearchContent.Offline -> Notice(
			NoticeKind.Offline,
			stringResource(look.offlineTitle),
			stringResource(look.offlineMessage),
			stringResource(R.string.crackflix_browse_retry),
		)
		is SearchContent.Failed -> Notice(
			NoticeKind.Error,
			stringResource(R.string.crackflix_search_error_title),
			content.message ?: stringResource(R.string.crackflix_search_error_message),
			stringResource(R.string.crackflix_browse_retry),
		)
		is SearchContent.Blocked -> content.notice
		else -> null
	}
	val list = remember(content, state.suggestions, isBlank) {
		when {
			isBlank -> ResultList(query = "", rows = state.suggestions.filter { it.isShown() })
			content is SearchContent.Results -> content.toList()
			else -> null
		}
	}
	when {
		notice != null ->
			NoticePanel(notice, Modifier.padding(start = ResultsClip.px, end = 56.px), ResultsRegion, onExit, actions.onNotice)
		list != null && (list.top != null || list.rows.isNotEmpty()) ->
			SearchResultsColumn(list, look.results, actions, scroll, isTyping, onExit)
		isBlank -> IdleHint()
		state.isSearching && content !is SearchContent.Results -> ResultsPlaceholder(look.results)
		content is SearchContent.Results -> NoticePanel(
			Notice(
				NoticeKind.NoResults,
				stringResource(R.string.crackflix_search_no_results_title, content.query),
				stringResource(R.string.crackflix_search_no_results_message),
			),
			Modifier.padding(start = ResultsClip.px, end = 56.px),
			onAction = {},
		)
		else -> IdleHint()
	}
	val resultsEnd = look.results.top + (list?.height(look.results) ?: 0)
	if (!look.isLegendBelowKeys && resultsEnd < LegendTop) {
		KeyLegend(Modifier.padding(start = ResultsStart.px, top = LegendTop.px), isCompact = true)
	}
}

private const val LegendTop = 1016

private fun MediaRow.isShown() = cards.isNotEmpty() || isLoading

private fun SearchContent.Results.toList() = ResultList(query, top, rows.filter { it.isShown() || it.id in notices }, notices)

@Composable
private fun IdleHint() {
	val colors = CrackflixTheme.colors
	Column(
		Modifier.padding(start = ResultsClip.px, end = 56.px).fillMaxSize(),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(22.px, Alignment.CenterVertically),
	) {
		Icon(CrackflixIcons.Search, 44.px, tint = colors.ink(.2f), strokeWidth = 1.6f)
		Text(
			stringResource(R.string.crackflix_search_idle),
			rubik(400, 19, 1.5),
			Modifier.widthIn(max = 560.px),
			color = colors.ink(.44f),
			maxLines = 2,
			align = TextAlign.Center,
		)
	}
}
