package app.crackflix.tv.player

import android.content.Context
import org.jellyfin.androidtv.constant.getQualityProfiles
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.androidtv.preference.UserSettingPreferences
import org.jellyfin.androidtv.preference.constant.NextUpBehavior
import org.jellyfin.androidtv.ui.playback.stillwatching.TIMEOUT_IN_MS

/** What the settings say about playing. Times are in milliseconds. */
interface PlayerPreferences {
	val skipBack: Long
	val skipForward: Long

	/** Whether the next item of the queue is offered at the end of one. */
	val offersNext: Boolean

	/** Whether that offer has a picture and a description. */
	val showsNextDetails: Boolean

	/** How long the next item is offered before it starts by itself. Zero when it never does. */
	val nextTimeout: Long

	/** How long somebody has to say that they are still watching. */
	val watchingTimeout: Long

	/** The highest bitrate, one of [bitrates]. */
	var maxBitrate: String

	/** Limits to return to when [maxBitrate] is too low for a file that shall stay as it is, best first. */
	val fallbackBitrates: List<String>

	/** The limits to choose from in Mbit/s, highest first. */
	val bitrates: List<String>
}

class StoredPlayerPreferences(
	private val context: Context,
	private val preferences: UserPreferences,
	private val settings: UserSettingPreferences,
) : PlayerPreferences {
	override val skipBack get() = settings[UserSettingPreferences.skipBackLength].toLong()
	override val skipForward get() = settings[UserSettingPreferences.skipForwardLength].toLong()
	override val offersNext get() = preferences[UserPreferences.nextUpBehavior] != NextUpBehavior.DISABLED
	override val showsNextDetails get() = preferences[UserPreferences.nextUpBehavior] == NextUpBehavior.EXTENDED
	override val nextTimeout get() = preferences[UserPreferences.nextUpTimeout].toLong()
	override val watchingTimeout get() = TIMEOUT_IN_MS.toLong()
	override val bitrates by lazy { getQualityProfiles(context).keys.toList() }

	/** The limit chosen in the player, and the one from before that. */
	private var chosenBitrate: String? = null
	private var earlierBitrate: String? = null

	override val fallbackBitrates get() = listOfNotNull(earlierBitrate, UserPreferences.maxBitrate.defaultValue)

	override var maxBitrate
		get() = preferences[UserPreferences.maxBitrate]
		set(value) {
			if (maxBitrate != chosenBitrate) earlierBitrate = maxBitrate
			chosenBitrate = value
			preferences[UserPreferences.maxBitrate] = value
		}
}
