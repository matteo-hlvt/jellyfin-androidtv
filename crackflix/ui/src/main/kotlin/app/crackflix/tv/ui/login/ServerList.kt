package app.crackflix.tv.ui.login

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.ListRow
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.rememberPivotScroller
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** One line of the list: a heading, a server, or a line that takes the place of servers. Heights are design pixels. */
private sealed class ServerLine(val key: String, val height: Int) {
	class Heading(key: String, @StringRes val label: Int, val isBusy: Boolean) : ServerLine("heading:$key", 34)
	class Server(val entry: ServerEntry, val canRemove: Boolean) : ServerLine(entry.id, 68)
	class Note(@StringRes val title: Int, @StringRes val hint: Int?) : ServerLine("note", 68)
}

private fun linesOf(state: ServerState): List<ServerLine> = buildList {
	if (state.saved.isNotEmpty()) {
		add(ServerLine.Heading("saved", R.string.crackflix_login_servers_saved, isBusy = false))
		state.saved.mapTo(this) { ServerLine.Server(it, canRemove = true) }
	}
	add(ServerLine.Heading("found", R.string.crackflix_login_servers_found, isBusy = state.isSearching))
	state.found.mapTo(this) { ServerLine.Server(it, canRemove = false) }
	if (state.found.isEmpty()) {
		add(
			when {
				state.isOffline -> ServerLine.Note(R.string.crackflix_login_servers_offline, R.string.crackflix_login_servers_offline_hint)
				state.isSearching -> ServerLine.Note(R.string.crackflix_login_servers_looking, null)
				else -> ServerLine.Note(R.string.crackflix_login_servers_none, R.string.crackflix_login_servers_none_hint)
			},
		)
	}
}

/** Saved servers above the ones on the network, in one list that scrolls with focus. */
@Composable
internal fun ServerList(
	state: ServerState,
	group: FocusGroup,
	modifier: Modifier = Modifier,
	onExit: (Move) -> Boolean,
	onRemove: (ServerEntry) -> Unit,
	onSelect: (ServerEntry) -> Unit,
) {
	val density = LocalDensity.current
	val list = rememberLazyListState()
	val lines = remember(state.saved, state.found, state.isSearching, state.isOffline) { linesOf(state) }
	val starts = remember(lines) { lines.runningFold(0) { start, line -> start + line.height + Gap } }
	val scroller = rememberPivotScroller(list) { index -> with(density) { starts[index.coerceAtMost(lines.lastIndex)].px.toPx() } }
	SideEffect {
		group.onReveal = { index ->
			val line = lines.indexOfFirst { it.key == group.keys.getOrNull(index) }
			// Whole lines stay in view above the focused one, so the top edge never cuts through a server.
			with(density) { scroller.scrollTo(starts[(line - LinesAbove).coerceAtLeast(0)].px.toPx(), Viewport.px.toPx()) }
		}
	}
	LazyColumn(
		state = list,
		modifier = modifier.fillMaxWidth().focusGroup(group, FocusLayout.Column, onExit),
		contentPadding = PaddingValues(vertical = 4.px),
		verticalArrangement = Arrangement.spacedBy(Gap.px),
		userScrollEnabled = false,
	) {
		items(lines, key = { it.key }) { line ->
			when (line) {
				is ServerLine.Heading -> SectionHeading(line)
				is ServerLine.Note -> NoteLine(line)
				is ServerLine.Server -> ServerRow(
					entry = line.entry,
					isConnecting = line.entry.id == state.connectingId,
					group = group,
					onRemove = { onRemove(line.entry) }.takeIf { line.canRemove },
				) { onSelect(line.entry) }
			}
		}
	}
}

@Composable
private fun SectionHeading(line: ServerLine.Heading) {
	Row(
		Modifier.fillMaxWidth().height(line.height.px).padding(horizontal = 4.px),
		horizontalArrangement = Arrangement.SpaceBetween,
		verticalAlignment = Alignment.CenterVertically,
	) {
		Kicker(stringResource(line.label), Modifier.semantics { heading() }, size = 12.0)
		if (line.isBusy) Kicker(stringResource(R.string.crackflix_login_servers_searching), size = 12.0)
	}
}

@Composable
private fun NoteLine(line: ServerLine.Note) {
	val colors = CrackflixTheme.colors
	Column(
		Modifier.fillMaxWidth().heightIn(min = line.height.px).padding(horizontal = 4.px).semantics(mergeDescendants = true) {
			liveRegion = LiveRegionMode.Polite
		},
		verticalArrangement = Arrangement.spacedBy(7.px, Alignment.CenterVertically),
	) {
		Text(stringResource(line.title), rubik(500, 17, 1.2), color = colors.ink(.84f))
		if (line.hint != null) Text(stringResource(line.hint), rubik(400, 15, 1.3), color = colors.ink(.55f))
	}
}

@Composable
private fun ServerRow(entry: ServerEntry, isConnecting: Boolean, group: FocusGroup, onRemove: (() -> Unit)?, onPress: () -> Unit) {
	val remove = stringResource(R.string.crackflix_login_server_remove)
	ListRow(
		label = entry.name,
		group = group,
		key = entry.id,
		modifier = Modifier.semantics {
			if (onRemove != null) {
				customActions = listOf(
					CustomAccessibilityAction(remove) {
						onRemove()
						true
					},
				)
			}
		},
		icon = CrackflixIcons.Server,
		detail = entry.address,
		value = if (isConnecting) stringResource(R.string.crackflix_login_servers_connecting) else null,
		trailing = {
			if (!isConnecting) {
				if (entry.isCurrent) {
					TintedChip(
						stringResource(R.string.crackflix_login_servers_current).uppercase(),
						ChipTone.Cyan,
						height = 25,
						style = mono(500, 11, 1, .08),
					)
				}
				ServerStatusChip(entry.status)
			}
		},
		onLongPress = onRemove,
		onPress = onPress,
	)
}

private const val Gap = 5

/** Height of the list on the page: six servers. */
private const val Viewport = 441

/** Lines above the focused one that stay in view while the list scrolls. */
private const val LinesAbove = 2
