package app.crackflix.tv.profile

import android.content.Context
import app.crackflix.tv.library.ItemArt
import app.crackflix.tv.ui.shell.ProfileBadge
import app.crackflix.tv.ui.theme.CrackflixAppearance
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.jellyfin.sdk.model.api.UserDto
import java.util.UUID

/** The profile that is signed in, and what it chose in this app. */
@OptIn(ExperimentalCoroutinesApi::class)
class ProfileRepository(
	private val users: UserRepository,
	private val art: ItemArt,
	scope: CoroutineScope,
	private val open: (UUID) -> ProfilePreferences,
) {
	constructor(context: Context, users: UserRepository, art: ItemArt, scope: CoroutineScope) :
		this(users, art, scope, { user -> ProfilePreferences(context, user) })

	private val opened = HashMap<UUID, ProfilePreferences>()

	// Signing out leaves the last profile in place, so the page behind the transition to the profile picker does not change.
	private val profile = users.currentUser.filterNotNull()

	/** How the pages look for the profile that is signed in. */
	val appearance: StateFlow<CrackflixAppearance> = profile
		.flatMapLatest { user -> preferencesOf(user.id).changes }
		.map { it.appearance }
		.stateIn(scope, SharingStarted.Eagerly, users.currentUser.value?.let { preferencesOf(it.id).appearance } ?: CrackflixAppearance())

	/** Name and picture for the rail. */
	val badge: StateFlow<ProfileBadge> = profile
		.map(::badgeOf)
		.stateIn(scope, SharingStarted.Eagerly, users.currentUser.value?.let(::badgeOf) ?: ProfileBadge(""))

	/** The choices of the profile that is signed in, or null when nobody is. */
	val preferences: ProfilePreferences? get() = users.currentUser.value?.let { preferencesOf(it.id) }

	private fun badgeOf(user: UserDto) = ProfileBadge(user.name.orEmpty(), art.portrait(user))

	private fun preferencesOf(user: UUID) = synchronized(opened) { opened.getOrPut(user) { open(user) } }
}
