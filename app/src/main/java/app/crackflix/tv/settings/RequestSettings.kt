package app.crackflix.tv.settings

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.SeerrSettings
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.settings.SettingsSectionId
import org.jellyfin.androidtv.R

/** The request server and the connection of this profile to it. */
internal class RequestSettings(private val server: RequestServer) : SettingsPart {
	private var version: String? = null

	private val SeerrState.settingsOrNull: SeerrSettings?
		get() = when (this) {
			is SeerrState.Linked -> settings
			is SeerrState.NotLinked -> settings
			else -> null
		}

	override val id = SettingsSectionId.Requests

	override fun SettingsContent.describe() {
		val client = server.client
		if (client == null) {
			notice = Notice(
				NoticeKind.Empty,
				strings[R.string.crackflix_settings_requests_title],
				strings[R.string.crackflix_settings_requests_missing],
			)
			return
		}
		val state = client.state.value
		val settings = state.settingsOrNull
		connection(
			id = "requests",
			name = settings?.title ?: strings[R.string.crackflix_request_search_source],
			address = client.origin.value,
			software = R.string.crackflix_request_search_source,
			version = settings?.let { it.version ?: version },
			answer = server.answerTime.value.takeIf { settings != null },
			fallback = statusOf(state),
			detail = strings[R.string.crackflix_requests_demo_detail].takeIf { server.isDemo },
			enabled = state !is SeerrState.Checking,
			check = if (state is SeerrState.OtherServer) null else ::check,
		)
		group(R.string.crackflix_settings_profile) { profile(state) }
	}

	private fun SettingsContent.Rows.profile(state: SeerrState) {
		if (state is SeerrState.NotLinked) {
			action(
				SettingsAction.ConnectRequests,
				R.string.crackflix_requests_connect,
				strings[R.string.crackflix_requests_connect_detail],
				CrackflixIcons.Link,
			)
		}
		if (state is SeerrState.Linked) {
			action(
				"disconnect-requests",
				R.string.crackflix_requests_disconnect,
				strings[R.string.crackflix_requests_disconnect_detail],
				CrackflixIcons.Unplug,
				isDestructive = true,
				confirmation = strings.confirmation(
					R.string.crackflix_requests_disconnect_title,
					R.string.crackflix_requests_disconnect_message,
					R.string.crackflix_requests_disconnect_confirm,
				),
			) {
				// The profile the question was about, even if somebody else is signed in by now.
				server.client?.signOut(state.profile)
				check()
			}
		}
	}

	override suspend fun load(update: () -> Unit) {
		val client = server.client ?: return
		client.state.collect { state ->
			update()
			if (state is SeerrState.NotChecked) client.connect()
			else if (state.settingsOrNull != null && version == null) {
				version = client.serverVersion()
				update()
			}
		}
	}

	private suspend fun check() {
		val client = server.client ?: return
		if (client.connect().settingsOrNull != null) version = client.serverVersion()
	}

	private fun statusOf(state: SeerrState): Int = when (state) {
		SeerrState.NoProfile, is SeerrState.NotChecked, is SeerrState.Checking -> R.string.crackflix_settings_checking
		is SeerrState.OtherServer -> R.string.crackflix_requests_status_other_server
		is SeerrState.NotLinked, is SeerrState.Linking -> R.string.crackflix_requests_status_not_connected
		is SeerrState.Linked -> R.string.crackflix_requests_status_connected
		is SeerrState.Unavailable -> when (state.problem) {
			is AccessProblem.GateBlocked -> R.string.crackflix_requests_status_locked
			is AccessProblem.Unreachable -> R.string.crackflix_requests_status_unreachable
			is AccessProblem.Down -> R.string.crackflix_settings_no_answer
			AccessProblem.NotSeerr, AccessProblem.NotSetUp, AccessProblem.NotJellyfin -> R.string.crackflix_requests_status_unusable
		}
	}
}
