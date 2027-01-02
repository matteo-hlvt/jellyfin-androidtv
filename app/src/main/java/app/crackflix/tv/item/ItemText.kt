package app.crackflix.tv.item

import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.PersonKind
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/** Words and numbers about a single item, for its page and for the player. */
class ItemText(private val strings: Strings, private val text: MediaText, private val clock: Clock = Clock.systemDefaultZone()) {
	private val shortCodes by lazy { Locale.getISOLanguages().associateBy { Locale.forLanguageTag(it).isO3Language } }

	val today: LocalDate get() = LocalDate.now(clock)

	/** "S4 E9", or null for an episode without a number. */
	fun number(episode: BaseItemDto): String? {
		val season = episode.parentIndexNumber ?: return null
		return strings[R.string.crackflix_item_number, season, episode.indexNumber ?: return null]
	}

	/** "E09" */
	fun shortNumber(episode: BaseItemDto): String? = text.episode(null, episode.indexNumber)

	/** "Season 4", also for an episode that does not know the name of its season. */
	fun season(item: BaseItemDto): String? {
		val isSeason = item.type == BaseItemKind.SEASON
		val number = if (isSeason) item.indexNumber else item.parentIndexNumber
		return (if (isSeason) item.name else item.seasonName) ?: when (number) {
			null -> null
			0 -> strings[R.string.crackflix_item_specials]
			else -> strings[R.string.crackflix_item_season, number]
		}
	}

	/** "48.2 GB" */
	fun size(bytes: Long): String = when {
		bytes >= Giga -> strings[R.string.crackflix_item_gigabytes, decimal(bytes / Giga)]
		else -> strings[R.string.crackflix_item_megabytes, (bytes / Mega).roundToInt()]
	}

	/** "54 Mbps" */
	fun bitrate(bits: Int): String = when {
		bits >= 10 * Mega -> strings[R.string.crackflix_item_megabits, (bits / Mega).roundToInt()]
		bits >= Mega -> strings[R.string.crackflix_item_megabits, decimal(bits / Mega)]
		else -> strings[R.string.crackflix_item_kilobits, (bits / Kilo).roundToInt()]
	}

	/** The same for a limit as the settings store it: a number of megabits, like "0.72". */
	fun bitrateLimit(megabits: String): String = bitrate((megabits.toDouble() * Mega).roundToInt())

	/** "3 days ago", and the date when that was more than a month ago. */
	fun added(date: LocalDateTime): String {
		val days = ChronoUnit.DAYS.between(date.toLocalDate(), today).toInt()
		return when {
			days == 0 -> strings[R.string.crackflix_item_today]
			days == 1 -> strings[R.string.crackflix_item_yesterday]
			days in 2..RecentDays -> strings.quantity(R.plurals.crackflix_item_days_ago, days)
			else -> text.date(date.toLocalDate())
		}
	}

	/** What somebody did for a title: "Director". Null for kinds of work there is no word for here. */
	fun role(kind: PersonKind): String? = when (kind) {
		PersonKind.ACTOR -> R.string.crackflix_item_role_actor
		PersonKind.GUEST_STAR -> R.string.crackflix_item_role_guest
		PersonKind.DIRECTOR -> R.string.crackflix_item_role_director
		PersonKind.WRITER -> R.string.crackflix_item_role_writer
		PersonKind.PRODUCER -> R.string.crackflix_item_role_producer
		PersonKind.COMPOSER -> R.string.crackflix_item_role_composer
		PersonKind.CREATOR -> R.string.crackflix_item_role_creator
		PersonKind.EDITOR -> R.string.crackflix_item_role_editor
		else -> null
	}?.let { strings[it] }

	/** The trade that goes with a role: "Directing". */
	fun department(kind: PersonKind): String? = when (kind) {
		PersonKind.ACTOR, PersonKind.GUEST_STAR -> R.string.crackflix_item_department_acting
		PersonKind.DIRECTOR -> R.string.crackflix_item_department_directing
		PersonKind.WRITER, PersonKind.CREATOR -> R.string.crackflix_item_department_writing
		PersonKind.PRODUCER -> R.string.crackflix_item_department_production
		PersonKind.COMPOSER -> R.string.crackflix_item_department_music
		PersonKind.EDITOR -> R.string.crackflix_item_department_editing
		else -> null
	}?.let { strings[it] }

	/** Name of a language the server gives as a code of three letters, such as "eng" or "fre". */
	fun language(code: String?): String? {
		if (code.isNullOrBlank() || code in NoLanguage) return null
		val short = Bibliographic[code] ?: shortCodes[code] ?: code
		return Locale.forLanguageTag(short).displayLanguage.takeIf { it.isNotEmpty() }?.replaceFirstChar { it.titlecase(Locale.getDefault()) }
	}

	private fun decimal(value: Double) = "%.1f".format(Locale.getDefault(), value).removeSuffix(".0").removeSuffix(",0")

	private companion object {
		const val Kilo = 1e3
		const val Mega = 1e6
		const val Giga = 1e9
		const val RecentDays = 30

		val NoLanguage = setOf("und", "mis", "mul", "zxx")

		/** Older codes that media files still use. */
		val Bibliographic = mapOf(
			"alb" to "sq", "arm" to "hy", "baq" to "eu", "bur" to "my", "chi" to "zh", "cze" to "cs", "dut" to "nl", "fre" to "fr",
			"geo" to "ka", "ger" to "de", "gre" to "el", "ice" to "is", "mac" to "mk", "may" to "ms", "per" to "fa", "rum" to "ro",
			"slo" to "sk", "tib" to "bo", "wel" to "cy",
		)
	}
}
