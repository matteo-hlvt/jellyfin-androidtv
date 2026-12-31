package app.crackflix.tv.settings

import app.crackflix.tv.login.ServerCheck
import app.crackflix.tv.login.withoutCredentials
import app.crackflix.tv.profile.HomeScreenRows
import app.crackflix.tv.requests.RequestServer
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsFact
import app.crackflix.tv.ui.settings.SettingsSectionId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.model.AuthenticationSortBy
import org.jellyfin.androidtv.auth.model.PrivateUser
import org.jellyfin.androidtv.auth.repository.AuthenticationRepository
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.ServerUserRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.androidtv.auth.store.AuthenticationPreferences
import org.jellyfin.androidtv.preference.constant.UserSelectBehavior
import org.jellyfin.sdk.Jellyfin
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.api.client.extensions.sessionApi
import timber.log.Timber
import kotlin.time.Duration

/**
 * The server this television is connected to, and the profiles on it.
 *
 * @param scope outlives the page, which closes on a sign-out.
 */
internal class AccountSettings(
	private val servers: ServerRepository,
	private val storedUsers: ServerUserRepository,
	private val sessions: SessionRepository,
	private val users: UserRepository,
	private val authentication: AuthenticationRepository,
	private val check: ServerCheck,
	private val preferences: AuthenticationPreferences,
	private val jellyfin: Jellyfin,
	private val requests: RequestServer,
	private val homeScreen: HomeScreenRows,
	private val scope: CoroutineScope,
) : SettingsPart {
	private sealed interface Answer {
		data object Waiting : Answer
		data object Missing : Answer
		data class After(val time: Duration) : Answer
	}

	private var answer: Answer = Answer.Waiting

	override val id = SettingsSectionId.Server

	override fun SettingsContent.describe() {
		val server = servers.currentServer.value
		if (server != null) group(R.string.crackflix_settings_connection) {
			add(
				FactsBlock(
					"server",
					listOfNotNull(
						SettingsFact(strings[R.string.crackflix_settings_server_name], server.name),
						SettingsFact(strings[R.string.crackflix_settings_server_address], withoutCredentials(server.address)),
						server.version?.let { SettingsFact(strings[R.string.crackflix_settings_server_version], it) },
						when (val answer = answer) {
							Answer.Waiting -> SettingsFact(strings[R.string.crackflix_settings_server_answer], strings[R.string.crackflix_settings_checking])
							Answer.Missing -> SettingsFact(strings[R.string.crackflix_settings_server_answer], strings[R.string.crackflix_settings_no_answer])
							is Answer.After -> SettingsFact(
								strings[R.string.crackflix_settings_server_answer],
								strings[R.string.crackflix_settings_milliseconds, answer.time.inWholeMilliseconds.coerceAtLeast(1)],
								isGood = true,
							)
						},
					),
				),
			)
			action(
				"check-server",
				R.string.crackflix_settings_check,
				icon = CrackflixIcons.Activity,
				button = R.string.crackflix_settings_check_button,
				buttonIcon = CrackflixIcons.RefreshCw,
			) { measure(server.address) }
		}

		group(R.string.crackflix_settings_profile) {
			action(
				SettingsAction.SwitchProfile,
				R.string.crackflix_settings_switch,
				strings[R.string.crackflix_settings_switch_detail, users.currentUser.value?.name.orEmpty()],
				CrackflixIcons.Users,
			)
			action(
				SettingsAction.SignOut,
				R.string.crackflix_settings_sign_out,
				strings[R.string.crackflix_settings_sign_out_detail],
				CrackflixIcons.LogOut,
				isDestructive = true,
				confirmation = strings.confirmation(
					R.string.crackflix_settings_sign_out_title,
					R.string.crackflix_settings_sign_out_message,
					R.string.crackflix_settings_sign_out,
				),
			)
		}
		group(R.string.crackflix_settings_start) { start() }
	}

	private fun SettingsContent.Rows.start() {
		val profiles = servers.storedServers.value
			.flatMap { server -> storedUsers.getStoredServerUsers(server).map { keyOf(it) to (it.name to server.name) } }
			.toMap()
		val hasSeveralServers = servers.storedServers.value.size > 1
		val automatic = StoredValue(LastUsed, ::automaticProfile, ::setAutomaticProfile)
		val asksAlways = preferences.stored(AuthenticationPreferences.alwaysAuthenticate)
		choice(
			id = "automatic-sign-in",
			value = automatic,
			title = strings[R.string.crackflix_settings_automatic],
			options = listOf(LastUsed, Nobody) + profiles.keys,
			enabled = !asksAlways.current,
			canStep = false,
			explain = { key -> profiles[key]?.second?.takeIf { hasSeveralServers } },
		) { key ->
			when (key) {
				LastUsed -> strings[R.string.crackflix_settings_automatic_last]
				Nobody -> strings[R.string.crackflix_settings_automatic_ask]
				else -> profiles.getValue(key).first
			}
		}
		toggle(
			"always-sign-in",
			asksAlways,
			R.string.crackflix_settings_always_sign_in,
			R.string.crackflix_settings_always_sign_in_detail,
		)
		choice(
			"profile-order",
			preferences.storedChoice(AuthenticationPreferences.sortBy),
			R.string.crackflix_settings_profile_order,
			AuthenticationSortBy.entries,
		)
	}

	private fun automaticProfile(): String = when (preferences[AuthenticationPreferences.autoLoginUserBehavior]) {
		UserSelectBehavior.LAST_USER -> LastUsed
		UserSelectBehavior.DISABLED -> Nobody
		UserSelectBehavior.SPECIFIC_USER ->
			keyOf(preferences[AuthenticationPreferences.autoLoginServerId], preferences[AuthenticationPreferences.autoLoginUserId])
	}

	private fun setAutomaticProfile(key: String) {
		preferences[AuthenticationPreferences.autoLoginUserBehavior] = when (key) {
			LastUsed -> UserSelectBehavior.LAST_USER
			Nobody -> UserSelectBehavior.DISABLED
			else -> UserSelectBehavior.SPECIFIC_USER
		}
		val (server, user) = key.split(KeySeparator).takeIf { it.size == 2 } ?: listOf("", "")
		preferences[AuthenticationPreferences.autoLoginServerId] = server
		preferences[AuthenticationPreferences.autoLoginUserId] = user
	}

	private fun keyOf(user: PrivateUser) = keyOf(user.serverId.toString(), user.id.toString())

	private fun keyOf(server: String, user: String) = "$server$KeySeparator$user"

	override suspend fun load(update: () -> Unit) {
		servers.loadStoredServers()
		update()
		servers.currentServer.value?.let { measure(it.address) }
		update()
	}

	private suspend fun measure(address: String) {
		answer = check.ping(address)?.let(Answer::After) ?: Answer.Missing
	}

	/** Forgets the sign-in of the current profile, here and on the servers. It stays in the list, and needs a new approval to be used. */
	fun signOut() {
		val session = sessions.currentSession.value ?: return
		val server = servers.currentServer.value ?: return
		val user = storedUsers.getStoredServerUsers(server).find { it.id == session.userId } ?: return
		authentication.logout(user)
		requests.forget(user.serverId, user.id)
		homeScreen.clear()
		// With a client of its own, because the shared one belongs to whoever signs in next.
		val api = jellyfin.createApi(server.address, session.accessToken)
		scope.launch {
			try {
				api.sessionApi.reportSessionEnded()
			} catch (error: ApiClientException) {
				Timber.w("The server keeps the sign-in: ${error::class.simpleName}")
			}
		}
	}

	private companion object {
		const val LastUsed = "last-used"
		const val Nobody = "nobody"
		const val KeySeparator = '/'
	}
}
