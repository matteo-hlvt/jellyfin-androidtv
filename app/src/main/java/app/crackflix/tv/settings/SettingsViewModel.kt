package app.crackflix.tv.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.profile.ProfilePreferences
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.settings.SettingsSection
import app.crackflix.tv.ui.settings.SettingsState
import app.crackflix.tv.ui.settings.UpdateAction
import app.crackflix.tv.ui.theme.CrackflixAccent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

/** Actions that lead away from the page, which takes care of them. */
internal object SettingsAction {
	const val SwitchProfile = "switch-profile"
	const val SignOut = "sign-out"
	const val ConnectRequests = "connect-requests"

	/** The settings of the original client. */
	const val Original = "original-settings"
	const val Licences = "licences"
}

/** Settings. Every change is kept at once, and shows at once. */
internal class SettingsViewModel(
	private val parts: List<SettingsPart>,
	private val server: ServerSettings,
	private val account: AccountSettings,
	private val strings: Strings,
	private val profile: () -> ProfilePreferences?,
) : ViewModel() {
	private var contents = emptyList<SettingsContent>()
	private var loading: Job? = null

	private val _state = MutableStateFlow(describe())
	val state: StateFlow<SettingsState> = _state.asStateFlow()

	/** Emits when the server did not accept a change, which has been taken back by then. */
	val failures: Flow<Unit> = server.failures.onEach { refresh() }

	private fun describe(): SettingsState {
		contents = parts.map { part -> SettingsContent(strings).apply { with(part) { describe() } } }
		return SettingsState(parts.zip(contents) { part, content -> SettingsSection(part.id, content.pane, content.badge) })
	}

	/** Shows the values as they are now. They can change outside of this page as well. */
	fun refresh() {
		// After a sign-out the page stays as it was until it is gone.
		if (profile() != null) _state.value = describe()
	}

	fun onShow() {
		refresh()
		loading?.cancel()
		loading = viewModelScope.launch { load() }
	}

	/** Gets the settings on the server again. */
	fun retry() {
		viewModelScope.launch { loadServer() }
	}

	private fun CoroutineScope.load() {
		launch { loadServer() }
		parts.forEach { part -> launch { part.load(::refresh) } }
	}

	private suspend fun loadServer() {
		server.load()
		refresh()
	}

	fun onChange(id: String, change: SettingsChange) {
		contents.firstNotNullOfOrNull { it.onChange[id] }?.invoke(change)
		refresh()
	}

	fun onTheme(isLight: Boolean) {
		profile()?.set(ProfilePreferences.isLight, isLight)
		refresh()
	}

	fun onAccent(accent: CrackflixAccent) {
		profile()?.set(ProfilePreferences.accent, accent)
		refresh()
	}

	fun onAction(id: String) {
		val action = contents.firstNotNullOfOrNull { it.onAction[id] } ?: return
		viewModelScope.launch {
			action()
			refresh()
		}
	}

	fun onUpdate(action: UpdateAction) {
		contents.firstNotNullOfOrNull { it.onUpdate }?.invoke(action)
		refresh()
	}

	fun signOut() = account.signOut()
}
