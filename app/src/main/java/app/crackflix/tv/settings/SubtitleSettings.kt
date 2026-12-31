package app.crackflix.tv.settings

import androidx.compose.ui.graphics.Color
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.SubtitleLook
import app.crackflix.tv.ui.settings.SubtitlePreviewBlock
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.preference.UserPreferences
import org.jellyfin.preference.Preference
import kotlin.math.roundToInt

/** How subtitles look, and which kinds the player shows itself. */
internal class SubtitleSettings(private val preferences: UserPreferences, private val television: Television) : SettingsPart {
	override val id = SettingsSectionId.Subtitles

	override fun SettingsContent.describe() {
		val size = preferences.stored(UserPreferences.subtitlesTextSize)
		val weight = preferences.stored(UserPreferences.subtitlesTextWeight)
		val color = colorOf(UserPreferences.subtitlesTextColor)
		val background = colorOf(UserPreferences.subtitlesBackgroundColor)
		val outline = colorOf(UserPreferences.subtitleTextStrokeColor)
		header = SubtitlePreviewBlock(
			"subtitle-preview",
			SubtitleLook(
				size = (size.current * television.designScale).roundToInt(),
				color = Color(color.current),
				background = Color(background.current),
				outline = Color(outline.current),
				isBold = weight.current >= SemiBold,
			),
		)
		group(R.string.crackflix_settings_text) {
			slider(
				id = "subtitle-size",
				value = size.map({ it.roundToInt() }, Int::toFloat),
				title = strings[R.string.pref_subtitles_size],
				steps = TextSizes,
				startIcon = CrackflixIcons.Type,
			) { it.toString() }
			slider(
				id = "subtitle-weight",
				value = weight,
				title = strings[R.string.pref_subtitles_weight],
				steps = Weights.keys.toList(),
			) { strings[Weights[it] ?: R.string.font_weight_400] }
			choice("subtitle-color", color, strings[R.string.crackflix_settings_subtitle_color], Colors.keys.toList()) { nameOf(it) }
		}
		group(R.string.crackflix_settings_subtitle_behind) {
			choice(
				id = "subtitle-outline",
				value = outline,
				title = strings[R.string.crackflix_settings_subtitle_outline],
				options = listOf(outline.none) + Colors.keys,
			) { nameOf(it) }
			choice(
				id = "subtitle-background",
				value = background,
				title = strings[R.string.crackflix_settings_subtitle_background],
				options = listOf(background.none, HalfBlack) + Colors.keys,
			) { nameOf(it) }
			slider(
				id = "subtitle-position",
				value = preferences.stored(UserPreferences.subtitlesOffsetPosition).map({ (it * Percent).roundToInt() }, { it / Percent }),
				title = strings[R.string.crackflix_settings_subtitle_position],
				steps = (0..MaxPosition step 2).toList(),
			) { strings[R.string.crackflix_settings_percent, it] }
		}
		group(R.string.crackflix_settings_subtitle_formats) {
			toggle("pgs", preferences.stored(UserPreferences.pgsDirectPlay), R.string.crackflix_settings_pgs, R.string.crackflix_settings_pgs_detail)
			toggle(
				"ass",
				preferences.stored(UserPreferences.assDirectPlay),
				R.string.crackflix_settings_ass,
				R.string.preference_enable_ass_description,
			)
			toggle(
				"burn-in",
				preferences.stored(UserPreferences.subtitlesBurnDuringTranscode),
				R.string.crackflix_settings_burn_in,
				R.string.crackflix_settings_burn_in_detail,
			)
		}
	}

	/** The original client keeps colours as numbers that may or may not have been extended to 64 bits. */
	private fun colorOf(preference: Preference<Long>): StoredValue<Int> {
		val stored = preferences.stored(preference).map(Long::toInt) { it.toLong() and OpaqueWhite }
		// Anything that cannot be seen is the same choice.
		return StoredValue(stored.default, { stored.current.let { if (it ushr AlphaShift == 0) stored.none else it } }) { stored.current = it }
	}

	/** The transparent colour of a choice, which is its default if that is transparent. */
	private val StoredValue<Int>.none: Int get() = if (default ushr AlphaShift == 0) default else 0

	private fun SettingsContent.nameOf(color: Int) = strings[
		when {
			color ushr AlphaShift == 0 -> R.string.lbl_none
			color == HalfBlack -> R.string.crackflix_color_half_black
			else -> Colors.getValue(color)
		},
	]

	private companion object {
		const val OpaqueWhite = 0xFFFFFFFFL
		const val AlphaShift = 24
		const val HalfBlack = 0x80000000.toInt()
		const val SemiBold = 600
		const val Percent = 100f
		const val MaxPosition = 80

		val TextSizes = (8..48 step 2).toList()

		val Weights = mapOf(
			100 to R.string.font_weight_100,
			200 to R.string.font_weight_200,
			300 to R.string.font_weight_300,
			400 to R.string.font_weight_400,
			500 to R.string.font_weight_500,
			600 to R.string.font_weight_600,
			700 to R.string.font_weight_700,
			800 to R.string.font_weight_800,
			900 to R.string.font_weight_900,
		)

		/** The colours the original client offers, which leaves their names to a picture. */
		val Colors = mapOf(
			0xFFFFFFFF.toInt() to R.string.crackflix_color_white,
			0xFF7F7F7F.toInt() to R.string.crackflix_color_grey,
			0xFF000000.toInt() to R.string.crackflix_color_black,
			0xFFEEDC00.toInt() to R.string.crackflix_color_yellow,
			0xFF00C800.toInt() to R.string.crackflix_color_green,
			0xFF009FDA.toInt() to R.string.crackflix_color_light_blue,
			0xFF0000C8.toInt() to R.string.crackflix_color_blue,
			0xFFD60080.toInt() to R.string.crackflix_color_pink,
			0xFFC80000.toInt() to R.string.crackflix_color_red,
		)
	}
}
