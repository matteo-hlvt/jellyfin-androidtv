package app.crackflix.tv.ui.detail

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Dialog
import app.crackflix.tv.ui.component.DialogFooter
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/**
 * A dialog on a detail page. Pages hold them in a map: pressing an action, or choosing a menu option, whose id is a key opens that
 * sheet instead of being reported.
 */
@Immutable
sealed interface DetailSheet {
	/** The files a title is available as: name, format line and size. [selected] is the one that will play. */
	data class Versions(val versions: List<Option>, val selected: String?) : DetailSheet

	/** For titles with several trailers. */
	data class Trailers(val trailers: List<Option>) : DetailSheet

	/** Less common actions. An option can open another sheet, such as a [Confirm] for deleting. */
	data class Menu(val options: List<Option>) : DetailSheet

	/** Null [playlists] are still loading. */
	data class Playlists(
		val playlists: List<Option>?,
		val hasFailed: Boolean = false,
		val canCreate: Boolean = true,
	) : DetailSheet

	/** Asks before something that cannot be undone. Confirming reports the id of the sheet as an action. */
	data class Confirm(val title: String, val message: String, val confirm: String) : DetailSheet
}

/** Id of the sheet the button in the version panel opens. */
const val VersionsSheet = "versions"

/** What the user can do on every detail page. */
@Immutable
class DetailActions(
	/** An action, menu option or confirmation that does not open a sheet. */
	val onAction: (String) -> Unit = {},
	val onVersion: (String) -> Unit = {},
	val onTrailer: (String) -> Unit = {},
	/** Adds the title to an existing playlist. */
	val onPlaylist: (String) -> Unit = {},
	/** Creates a playlist with this name and adds the title to it. */
	val onCreatePlaylist: (String) -> Unit = {},
	val onCard: (MediaRow, MediaCard) -> Unit = { _, _ -> },
	/** The sheet with this id is on screen, for content that is only loaded once somebody asks for it. */
	val onSheet: (String) -> Unit = {},
)

/** Remembers which sheet of a page is open. */
@Composable
internal fun rememberOpenSheet(): MutableState<String?> = rememberSaveable { mutableStateOf(null) }

/** Shows the open sheet, if there is one. [title] names what the page is about. */
@Composable
internal fun DetailSheets(sheets: Map<String, DetailSheet>, open: MutableState<String?>, title: String, actions: DetailActions) {
	val id = open.value ?: return
	LaunchedEffect(id) { actions.onSheet(id) }
	val close = { open.value = null }
	fun closeAnd(report: (String) -> Unit): (String) -> Unit = { choice ->
		close()
		report(choice)
	}
	when (val sheet = sheets[id] ?: return) {
		is DetailSheet.Versions -> OptionSheet(
			title = stringResource(R.string.crackflix_detail_versions_title),
			kicker = title,
			options = sheet.versions,
			selected = setOfNotNull(sheet.selected),
			width = 760,
			onSelect = closeAnd(actions.onVersion),
			onDismiss = close,
		)

		is DetailSheet.Trailers -> OptionSheet(
			title = stringResource(R.string.crackflix_detail_trailers_title),
			kicker = title,
			options = sheet.trailers,
			onSelect = closeAnd(actions.onTrailer),
			onDismiss = close,
		)

		is DetailSheet.Menu -> OptionSheet(
			title = stringResource(R.string.crackflix_detail_more),
			kicker = title,
			options = sheet.options,
			onSelect = sheets.opener(open, closeAnd(actions.onAction)),
			onDismiss = close,
		)

		is DetailSheet.Playlists -> PlaylistSheet(
			sheet,
			title,
			onPlaylist = closeAnd(actions.onPlaylist),
			onCreate = closeAnd(actions.onCreatePlaylist),
			onDismiss = close,
		)

		is DetailSheet.Confirm -> ConfirmDialog(sheet, onConfirm = { closeAnd(actions.onAction)(id) }, onDismiss = close)
	}
}

/** Opens the sheet with the pressed id, or passes the id to [onAction] when there is none. */
internal fun Map<String, DetailSheet>.opener(open: MutableState<String?>, onAction: (String) -> Unit): (String) -> Unit = { id ->
	if (id in this) open.value = id else onAction(id)
}

@Composable
private fun PlaylistSheet(
	sheet: DetailSheet.Playlists,
	title: String,
	onPlaylist: (String) -> Unit,
	onCreate: (String) -> Unit,
	onDismiss: () -> Unit,
) {
	var isNaming by rememberSaveable { mutableStateOf(false) }
	if (isNaming) {
		PlaylistNameDialog(title, onCreate, onDismiss = { isNaming = false })
		return
	}
	val new = Option(NewPlaylist, stringResource(R.string.crackflix_detail_playlist_new), icon = CrackflixIcons.Plus)
	val status = when {
		sheet.hasFailed -> stringResource(R.string.crackflix_detail_playlist_failed)
		sheet.playlists == null -> stringResource(R.string.crackflix_detail_playlist_loading)
		else -> null
	}
	OptionSheet(
		title = stringResource(R.string.crackflix_detail_playlist_title),
		kicker = title,
		options = listOfNotNull(new.takeIf { sheet.canCreate }, status?.let { Option(PlaylistStatus, it, enabled = false) }) +
			sheet.playlists.orEmpty(),
		onSelect = { if (it == NewPlaylist) isNaming = true else onPlaylist(it) },
		onDismiss = onDismiss,
	)
}

private const val NewPlaylist = "crackflix:new"
private const val PlaylistStatus = "crackflix:status"

@Composable
private fun ConfirmDialog(sheet: DetailSheet.Confirm, onConfirm: () -> Unit, onDismiss: () -> Unit) {
	Dialog(sheet.title, onDismiss, width = 680, entry = "buttons") {
		Text(sheet.title, rubik(600, 30, 1.15, -.014), Modifier.semantics { heading() }, maxLines = 2)
		Text(
			sheet.message,
			rubik(400, 18, 1.55),
			Modifier.padding(top = 14.px, bottom = 10.px),
			color = CrackflixTheme.colors.ink(.66f),
			maxLines = 6,
		)
		// Focus starts on the way out.
		val group = rememberFocusGroup("buttons", listOf("cancel", "confirm"))
		DialogFooter(group) {
			SecondaryButton(stringResource(R.string.crackflix_detail_cancel), group, "cancel", onPress = onDismiss)
			SecondaryButton(sheet.confirm, group, "confirm", active = ChipTone.Red, onPress = onConfirm)
		}
	}
}
