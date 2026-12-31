package app.crackflix.tv.settings

import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.seerr.AccessProblem
import app.crackflix.tv.seerr.MediaType
import app.crackflix.tv.seerr.Permissions
import app.crackflix.tv.seerr.Quota
import app.crackflix.tv.seerr.Quotas
import app.crackflix.tv.seerr.SeerrState
import app.crackflix.tv.seerr.getOrNull
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsFact
import app.crackflix.tv.ui.settings.SettingsSectionId
import org.jellyfin.androidtv.R

/** In whose name this profile requests titles, what it may do, and how to end that. */
internal class RequestSettings(private val server: RequestServer) : SettingsPart {
	private class Limits(val generation: Long, val quotas: Quotas)

	/** Those of the login they were asked for. */
	private var limits: Limits? = null

	override val id = SettingsSectionId.Requests

	override fun SettingsContent.describe() {
		val state = server.client?.state?.value
		if (state == null) {
			notice = Notice(
				NoticeKind.Empty,
				strings[R.string.crackflix_settings_requests_title],
				strings[R.string.crackflix_settings_requests_missing],
			)
			return
		}
		group(R.string.crackflix_settings_connection) {
			add(FactsBlock("requests", facts(strings, state)))
			connection(state)
		}
	}

	private fun facts(strings: Strings, state: SeerrState): List<SettingsFact> {
		val status = SettingsFact(strings[R.string.crackflix_requests_status], strings[statusOf(state)], isGood = state is SeerrState.Linked)
		val demo = SettingsFact(strings[R.string.crackflix_requests_demo], strings[R.string.crackflix_requests_demo_detail])
			.takeIf { server.isDemo }
		if (state !is SeerrState.Linked) return listOfNotNull(demo, status)
		val quotas = limits?.takeIf { it.generation == state.generation }?.quotas
		return listOfNotNull(
			demo,
			status,
			SettingsFact(strings[R.string.crackflix_requests_account], state.account.displayName),
			quotas?.movies?.let { SettingsFact(strings[R.string.crackflix_requests_movies_left], left(strings, it)) },
			quotas?.seasons?.let { SettingsFact(strings[R.string.crackflix_requests_seasons_left], left(strings, it)) },
			SettingsFact(strings[R.string.crackflix_requests_approval], strings[approvalOf(state.account.permissions)]),
		)
	}

	private fun SettingsContent.Rows.connection(state: SeerrState) {
		if (state is SeerrState.NotLinked) {
			action(
				SettingsAction.ConnectRequests,
				R.string.crackflix_requests_connect,
				strings[R.string.crackflix_requests_connect_detail],
				CrackflixIcons.Link,
			)
		}
		if (state !is SeerrState.OtherServer) {
			action(
				"check-requests",
				R.string.crackflix_settings_check,
				icon = CrackflixIcons.Activity,
				button = R.string.crackflix_settings_check_button,
				buttonIcon = CrackflixIcons.RefreshCw,
				enabled = state !is SeerrState.Checking,
			) { check() }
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
		var asked: Long? = null
		client.state.collect { state ->
			update()
			when (state) {
				is SeerrState.NotChecked -> client.connect()
				is SeerrState.Linked -> if (asked != state.generation) {
					asked = state.generation
					loadLimits(state)
					update()
				}

				else -> Unit
			}
		}
	}

	private suspend fun check() {
		val state = server.client?.connect()
		if (state is SeerrState.Linked) loadLimits(state)
	}

	private suspend fun loadLimits(state: SeerrState.Linked) {
		server.client?.requests?.quotas()?.getOrNull()?.let { limits = Limits(state.generation, it) }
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

	private fun left(strings: Strings, quota: Quota): String {
		val remaining = quota.remaining
		val limit = quota.limit
		val days = quota.days
		return when {
			remaining == null || limit == null -> strings[R.string.crackflix_requests_no_limit]
			days == null -> strings[R.string.crackflix_requests_left, remaining, limit]
			else -> strings[R.string.crackflix_requests_left_in_days, remaining, limit, days]
		}
	}

	private fun approvalOf(permissions: Permissions): Int {
		val movies = permissions.isAutoApproved(MediaType.MOVIE, is4k = false)
		val series = permissions.isAutoApproved(MediaType.SERIES, is4k = false)
		return when {
			movies && series -> R.string.crackflix_requests_approval_automatic
			movies -> R.string.crackflix_requests_approval_movies
			series -> R.string.crackflix_requests_approval_series
			else -> R.string.crackflix_requests_approval_manual
		}
	}
}
