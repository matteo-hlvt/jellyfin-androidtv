package app.crackflix.tv.requests.section

import app.crackflix.tv.seerr.LinkOffer
import app.crackflix.tv.seerr.ProfileKey
import app.crackflix.tv.ui.seerr.link.LinkProfile
import app.crackflix.tv.ui.shell.ProfileBadge
import kotlinx.coroutines.flow.StateFlow
import org.jellyfin.androidtv.auth.repository.ServerRepository
import org.jellyfin.androidtv.auth.repository.SessionRepository

/** Takes the name from the offer, because that is whom the answer goes to, and the picture only if it is of the same profile. */
internal class SignedInProfileFacts(
	private val sessions: SessionRepository,
	private val servers: ServerRepository,
	private val badge: StateFlow<ProfileBadge>,
) : ProfileFacts {
	override val serverName: String? get() = servers.currentServer.value?.name?.ifBlank { null }

	override fun describe(offer: LinkOffer): LinkProfile {
		val signedIn = sessions.currentSession.value?.let { ProfileKey.of(it.serverId.toString(), it.userId.toString()) }
		val picture = badge.value.takeIf { signedIn == offer.profile && it.name == offer.profileName }?.picture
		return LinkProfile(ProfileBadge(offer.profileName, picture), serverName)
	}
}
