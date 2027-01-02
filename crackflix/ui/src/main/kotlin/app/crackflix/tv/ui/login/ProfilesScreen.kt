package app.crackflix.tv.ui.login

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.key
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.isDown
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything the profiles page shows. */
@Immutable
data class ProfilesState(
	val frame: LoginFrame,
	val server: ServerBadge,
	/** Profiles on this TV for [server]. Null while they load. */
	val profiles: List<SavedProfile>? = null,
	/** The profile that is being signed in after it was picked. */
	val openingId: String? = null,
	/** The code in the small card. Without a code the card still opens the Quick Connect page. */
	val code: QuickConnectCode = QuickConnectCode.Loading,
	/** Takes the place of the profiles when they could not be read. */
	val notice: Notice? = null,
	/** The open password dialog, for a profile whose sign-in has expired. */
	val passwordSignIn: PasswordSignIn? = null,
)

class ProfilesActions(
	val onChangeServer: () -> Unit = {},
	val onSelect: (SavedProfile) -> Unit = {},
	/** Removes a profile from this TV. The user has confirmed it. */
	val onRemove: (SavedProfile) -> Unit = {},
	/** Opens the Quick Connect page. */
	val onAddAccount: () -> Unit = {},
	val onNoticeAction: () -> Unit = {},
	val onSignIn: (userName: String, password: String) -> Unit = { _, _ -> },
	/** Closes the password dialog and stops a running attempt. */
	val onCancelSignIn: () -> Unit = {},
	/** Handles BACK. Null leaves it to the app's navigation. */
	val onBack: (() -> Unit)? = null,
)

/** Picks one of the profiles on this TV. Holding select or MENU on a profile offers to remove it. */
@Composable
fun ProfilesScreen(state: ProfilesState, actions: ProfilesActions, modifier: Modifier = Modifier) {
	val isEmpty = state.notice == null && state.profiles?.isEmpty() == true
	val focus = rememberScreenFocus(if (isEmpty) AddAccountGroup else ProfilesGroup)
	var optionsFor by rememberSaveable { mutableStateOf<String?>(null) }
	var removing by rememberSaveable { mutableStateOf<String?>(null) }
	BackHandler(enabled = actions.onBack != null) { actions.onBack?.invoke() }

	val profiles = state.profiles.orEmpty()
	val row = rememberFocusGroup(ProfilesGroup, if (state.notice != null) listOf("action") else profiles.map { it.id }, owner = focus)
	val onRowExit = { move: Move ->
		when (move) {
			Move.Up -> focus.focus(ServerStripGroup)
			Move.Down -> focus.focus(AddAccountGroup)
			else -> false
		}
	}
	LoginPage(
		state.frame,
		focus,
		modifier,
		dimsCentre = true,
		onKey = { event ->
			val profile = profiles.find { it.id == row.focusedKey }
			(event.key == Key.Menu && event.isDown && profile != null).also { if (it) optionsFor = profile?.id }
		},
	) {
		val enterRow = { focus.focus(ProfilesGroup) }
		ServerStrip(state.server, actions.onChangeServer) { enterRow() || focus.focus(AddAccountGroup) }
		if (state.notice != null) {
			NoticePanel(
				state.notice,
				Modifier.align(Alignment.TopCenter).padding(top = 200.px).height(600.px),
				ProfilesGroup,
				onRowExit,
				actions.onNoticeAction,
			)
		} else {
			Heading(isEmpty)
			if (!isEmpty) {
				ProfileRow(
					profiles = state.profiles,
					openingId = state.openingId,
					group = row,
					onExit = onRowExit,
					onOptions = { optionsFor = it.id },
					onSelect = actions.onSelect,
				)
			}
		}
		AddAccountCard(
			code = state.code,
			isFirst = isEmpty,
			onExit = { it == Move.Up && (enterRow() || focus.focus(ServerStripGroup)) },
			onPress = actions.onAddAccount,
		)
	}

	profiles.find { it.id == optionsFor }?.let { profile ->
		OptionSheet(
			title = profile.name,
			kicker = stringResource(R.string.crackflix_login_profile_options),
			options = listOf(Option("remove", stringResource(R.string.crackflix_login_profile_remove), icon = CrackflixIcons.Trash2)),
			onSelect = {
				removing = profile.id
				optionsFor = null
			},
			onDismiss = { optionsFor = null },
		)
	}
	profiles.find { it.id == removing }?.let { profile ->
		RemoveDialog(
			title = stringResource(R.string.crackflix_login_profile_remove_title, profile.name),
			body = stringResource(R.string.crackflix_login_profile_remove_body),
			onRemove = { actions.onRemove(profile) },
			onDismiss = { removing = null },
		)
	}
	if (state.passwordSignIn != null) PasswordDialog(state.passwordSignIn, actions.onSignIn, actions.onCancelSignIn)
}

@Composable
private fun BoxScope.Heading(isEmpty: Boolean) {
	Column(
		Modifier.align(Alignment.TopCenter).padding(top = 326.px),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(16.px),
	) {
		Text(
			stringResource(if (isEmpty) R.string.crackflix_login_profiles_empty_title else R.string.crackflix_login_profiles_title),
			rubik(600, 44, 1.1, -.02).copy(shadow = textShadow(y = 4, blur = 24)),
			Modifier.semantics { heading() },
		)
		Text(
			stringResource(if (isEmpty) R.string.crackflix_login_profiles_empty_body else R.string.crackflix_login_profiles_body),
			rubik(400, 18).copy(shadow = textShadow(y = 2, blur = 14)),
			color = CrackflixTheme.colors.ink(.72f),
		)
	}
}

/** The way to another account: the current code, small. It cannot be scanned from here, so select opens the full page. */
@Composable
private fun BoxScope.AddAccountCard(code: QuickConnectCode, isFirst: Boolean, onExit: (Move) -> Boolean, onPress: () -> Unit) {
	val group = rememberFocusGroup(AddAccountGroup, listOf("open"))
	val focused by group.isFocused("open")
	val timeLeft = rememberTimeLeft((code as? QuickConnectCode.Ready)?.expiresAt)
	val hasExpired by remember(timeLeft) { derivedStateOf { timeLeft.value?.isZero == true } }
	val label = stringResource(if (isFirst) R.string.crackflix_login_add_first_account else R.string.crackflix_login_add_account)
	val value = (code as? QuickConnectCode.Ready)?.value
	val description = listOfNotNull(
		stringResource(R.string.crackflix_login_quick_connect),
		label,
		value?.takeIf { !hasExpired }?.let { stringResource(R.string.crackflix_login_code_description, it.toList().joinToString(" ")) },
	).joinToString(". ")
	Column(
		Modifier
			.align(Alignment.BottomEnd)
			.padding(end = 96.px, bottom = 76.px)
			.focusGroup(group, FocusLayout.Column, onExit)
			.focusItem(group, "open")
			.pressable(onPress = onPress)
			.semantics { contentDescription = description }
			.focusRing(rememberFocusTransition(focused), RoundedCornerShape(22.px), 22.px)
			.loginCard(22, hairline = .24f)
			.padding(horizontal = 27.px, vertical = 25.px)
			.clearAndSetSemantics {},
	) {
		CardChip(stringResource(R.string.crackflix_login_quick_connect), CrackflixIcons.Smartphone)
		Text(label, rubik(500, 15, 1.4), Modifier.padding(top = 14.px), color = CrackflixTheme.colors.ink(if (focused) 1f else .66f))
		val length = when (code) {
			is QuickConnectCode.Ready -> code.value.length
			is QuickConnectCode.Renewing -> code.length
			QuickConnectCode.Loading -> DefaultCodeLength
			else -> null
		}
		if (length != null) CodeBoxes(value.takeIf { !hasExpired }, CodeBoxSize.Small, Modifier.padding(top = 14.px), length)
	}
}

internal const val ProfilesGroup = "profiles"
internal const val AddAccountGroup = "add-account"
