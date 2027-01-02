package app.crackflix.tv.ui.seerr.detail

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.ListRow
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.component.RowDivider
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** The options this menu has, in the order they are shown. */
internal val RequestMenu.options: List<Pair<RequestOptionKind, RequestOption>>
	get() = listOfNotNull(
		quality?.let { RequestOptionKind.Quality to it },
		rootFolder?.let { RequestOptionKind.RootFolder to it },
		server?.let { RequestOptionKind.Server to it },
	)

/** False while choices load: the request would go out with values nobody has seen. */
internal val RequestMenu.isLoaded: Boolean get() = options.all { it.second.value != null }

/** An option stays reachable while its choices load, so that focus has somewhere to wait. */
private val RequestOption.canFocus: Boolean get() = value == null || choices.size > 1

/** Focus keys of [RequestOptionRows]. */
internal val RequestMenu.optionKeys: List<String?>
	get() = options.map { (kind, option) -> kind.name.takeIf { option.canFocus } } + NotifyKey.takeIf { notify != null }

private const val NotifyKey = "notify"

/**
 * The settings of a request and the profile it is made for. Left and Right step through the choices of a row, select lists them.
 * What cannot be changed is shown as a plain fact that focus skips.
 *
 * @param isLocked true while the request is on its way.
 * @param kicker stands above the settings. It is left out when there are none.
 */
@Composable
internal fun RequestOptionRows(
	menu: RequestMenu,
	group: FocusGroup,
	isLocked: Boolean,
	actions: SeerrTitleActions,
	onPick: (RequestOptionKind) -> Unit,
	kicker: String? = null,
) {
	Column {
		if (kicker != null && menu.options.isNotEmpty()) Kicker(kicker, Modifier.padding(bottom = 12.px))
		Column(verticalArrangement = Arrangement.spacedBy(5.px)) {
			menu.options.forEach { (kind, option) ->
				RequestOptionRow(kind, option, group, isLocked, onPick = { onPick(kind) }, onChange = { actions.onOption(kind, it) })
			}
			if (menu.profile != null) {
				FactLine(
					CrackflixIcons.User,
					stringResource(R.string.crackflix_seerr_detail_request_as),
					stringResource(R.string.crackflix_seerr_detail_request_as_you, menu.profile),
				)
			}
		}
		if (menu.notify != null) {
			if (menu.options.isNotEmpty() || menu.profile != null) RowDivider(Modifier.padding(top = 14.px, bottom = 12.px))
			ListRow(
				label = stringResource(R.string.crackflix_seerr_detail_notify),
				group = group,
				key = NotifyKey,
				modifier = Modifier.height(80.px),
				icon = CrackflixIcons.Bell,
				detail = menu.notify.detail,
				enabled = !isLocked,
				toggled = menu.notify.isOn,
				onStep = { step ->
					if (menu.notify.isOn != step > 0) actions.onNotify(step > 0)
					true
				},
			) { actions.onNotify(!menu.notify.isOn) }
		}
	}
}

/** The option whose choices are listed on top of a dialog. It is forgotten when they are not available any more. */
@Composable
internal fun rememberPicking(menu: RequestMenu, isLocked: Boolean): MutableState<RequestOptionKind?> {
	val picking = rememberSaveable { mutableStateOf<RequestOptionKind?>(null) }
	val canPick = !isLocked && menu.options.any { (kind, option) -> kind == picking.value && option.choices.size > 1 }
	LaunchedEffect(canPick) { if (!canPick) picking.value = null }
	return picking
}

/** Lists the choices of the option in [picking]. */
@Composable
internal fun RequestOptionPicker(menu: RequestMenu, picking: MutableState<RequestOptionKind?>, actions: SeerrTitleActions) {
	val kind = picking.value ?: return
	val option = menu.options.toMap()[kind] ?: return
	OptionSheet(
		title = stringResource(kind.label),
		options = option.choices,
		selected = setOfNotNull(option.selected),
		onSelect = {
			picking.value = null
			if (it != option.selected) actions.onOption(kind, it)
		},
		onDismiss = { picking.value = null },
	)
}

@Composable
private fun RequestOptionRow(
	kind: RequestOptionKind,
	option: RequestOption,
	group: FocusGroup,
	isLocked: Boolean,
	onPick: () -> Unit,
	onChange: (String) -> Unit,
) {
	val label = stringResource(kind.label)
	val value = option.value?.let { listOfNotNull(it, option.detail).joinToString(" · ") }
		?: stringResource(R.string.crackflix_seerr_detail_option_loading)
	if (!option.canFocus) return FactLine(kind.icon, label, value)
	val canPick = option.choices.size > 1
	ListRow(
		label = label,
		group = group,
		key = kind.name,
		icon = kind.icon,
		value = value,
		enabled = !isLocked,
		hasMore = canPick,
		onStep = { step ->
			val current = option.choices.indexOfFirst { it.id == option.selected }
			option.choices.getOrNull(current + step)?.let { onChange(it.id) }
			true
		},
	) { if (canPick) onPick() }
}

@get:StringRes
private val RequestOptionKind.label: Int
	get() = when (this) {
		RequestOptionKind.Quality -> R.string.crackflix_seerr_detail_quality
		RequestOptionKind.RootFolder -> R.string.crackflix_seerr_detail_root_folder
		RequestOptionKind.Server -> R.string.crackflix_seerr_detail_server
	}

private val RequestOptionKind.icon: CrackflixIcon
	get() = when (this) {
		RequestOptionKind.Quality -> CrackflixIcons.Gauge
		RequestOptionKind.RootFolder -> CrackflixIcons.Folder
		RequestOptionKind.Server -> CrackflixIcons.Server
	}

/** A row that only informs. It lines up with the rows around it that can be changed. */
@Composable
private fun FactLine(icon: CrackflixIcon, label: String, value: String) {
	val colors = CrackflixTheme.colors
	Row(
		Modifier.fillMaxWidth().height(64.px).padding(horizontal = 18.px).semantics(mergeDescendants = true) {},
		horizontalArrangement = Arrangement.spacedBy(15.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Icon(icon, 20.px, tint = colors.ink(.55f))
		Text(label, rubik(400, 17, 1.1), color = colors.ink(.84f))
		Text(value, rubik(400, 16), Modifier.weight(1f).widthIn(max = 400.px), color = colors.ink(.55f), align = TextAlign.End)
	}
}
