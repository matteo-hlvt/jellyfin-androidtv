package app.crackflix.tv.settings

import android.app.ActivityManager
import android.content.Context
import android.content.pm.ActivityInfo
import android.hardware.display.DisplayManager
import android.os.Build
import android.text.format.DateUtils
import android.text.format.Formatter
import android.view.Display
import androidx.core.content.getSystemService
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.settings.SettingsFact
import coil3.ImageLoader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jellyfin.androidtv.BuildConfig
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.constant.getQualityProfiles
import org.jellyfin.androidtv.data.repository.ExternalAppRepository
import org.jellyfin.androidtv.integration.LeanbackChannelWorker
import org.jellyfin.androidtv.util.componentName
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.format.FormatStyle
import kotlin.math.roundToInt

/** The television the app runs on, as far as Settings shows or changes something about it. */
internal class Television(
	private val context: Context,
	private val strings: Strings,
	private val images: ImageLoader,
	private val work: WorkManager,
	private val externalApps: ExternalAppRepository,
) {
	/** Another app that can play videos. [id] is stable, [name] is what the launcher calls it. */
	class Player(val id: String, val name: String, val app: ActivityInfo)

	/** How much of the disk the artwork takes, in bytes. */
	data class Cache(val used: Long, val limit: Long)

	val version: String get() = BuildConfig.VERSION_NAME

	/** The limits for a stream in Mbit/s, as they are stored. */
	val bitrates: List<String> by lazy { getQualityProfiles(context).keys.toList() }

	/** Pixels of the design, which is 1920 wide, per dp of this screen. */
	val designScale: Float get() = DesignWidth / context.resources.configuration.screenWidthDp

	val players: List<Player> by lazy {
		externalApps.getExternalPlayerApps(context).map { info ->
			Player(info.activityInfo.componentName.flattenToShortString(), info.loadLabel(context.packageManager).toString(), info.activityInfo)
		}
	}

	/** The app that plays videos instead of this one. */
	var player: Player?
		get() {
			val current = externalApps.getCurrentExternalPlayerApp(context) ?: return null
			return players.find { it.id == current.componentName.flattenToShortString() }
		}
		set(value) = externalApps.setExternalPlayerapp(value?.app)

	/** Whether the home screen of this television shows rows of apps. */
	val hasChannels: Boolean by lazy { LeanbackChannelWorker.isAvailable(context) }

	/** Fills or clears the rows on the home screen of the television. */
	fun updateChannels() {
		work.enqueue(OneTimeWorkRequestBuilder<LeanbackChannelWorker>().build())
	}

	/** Null when artwork is not kept. */
	suspend fun artworkCache(): Cache? = withContext(Dispatchers.IO) {
		images.diskCache?.let { Cache(it.size, it.maxSize) }
	}

	suspend fun clearArtworkCache() = withContext(Dispatchers.IO) {
		images.memoryCache?.clear()
		images.diskCache?.clear()
	}

	/** "1.2 GB" */
	fun size(bytes: Long): String = Formatter.formatShortFileSize(context, bytes)

	/** The day this version was put on the television. */
	val installedOn: String by lazy {
		val time = context.packageManager.getPackageInfo(context.packageName, 0).lastUpdateTime
		DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()))
	}

	/** "31 Dec 2026". Null when [date] is not a date such as "2026-12-31". */
	fun day(date: String): String? = try {
		DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(LocalDate.parse(date))
	} catch (_: DateTimeParseException) {
		null
	}

	/** The day and the time [millis] after the start of 1970, as this television writes them. */
	fun dateAndTime(millis: Long): String =
		DateUtils.formatDateTime(context, millis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)

	/** What there is to know about the hardware and the system. */
	fun facts(): List<SettingsFact> {
		val display = context.getSystemService<DisplayManager>()?.getDisplay(Display.DEFAULT_DISPLAY)
		return listOfNotNull(
			fact(R.string.crackflix_settings_device_name, deviceName),
			fact(R.string.crackflix_settings_device_system, strings[R.string.crackflix_settings_device_android, Build.VERSION.RELEASE]),
			display?.let { fact(R.string.crackflix_settings_device_display, resolution(it)) },
			display?.let { fact(R.string.crackflix_settings_device_hdr, hdr(it)) },
			fact(R.string.crackflix_settings_device_memory, memory()),
			fact(R.string.crackflix_settings_device_app, strings[R.string.crackflix_settings_version_code, version, BuildConfig.VERSION_CODE]),
		)
	}

	private fun fact(label: Int, value: String) = SettingsFact(strings[label], value)

	private val deviceName: String
		get() = if (Build.MODEL.startsWith(Build.MANUFACTURER, ignoreCase = true)) Build.MODEL else "${Build.MANUFACTURER} ${Build.MODEL}"

	private fun resolution(display: Display): String {
		val mode = display.mode
		// Some modes are reported upright.
		val width = maxOf(mode.physicalWidth, mode.physicalHeight)
		val height = minOf(mode.physicalWidth, mode.physicalHeight)
		return strings[R.string.crackflix_settings_device_resolution, width, height, mode.refreshRate.roundToInt()]
	}

	private fun hdr(display: Display): String {
		val types = when {
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> display.mode.supportedHdrTypes
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.N -> @Suppress("DEPRECATION") display.hdrCapabilities?.supportedHdrTypes
			else -> null
		}
		return HdrNames.filterKeys { types != null && it in types }.values.joinToString(" · ").ifEmpty { strings[R.string.lbl_none] }
	}

	private fun memory(): String {
		val memory = ActivityManager.MemoryInfo().also { context.getSystemService<ActivityManager>()?.getMemoryInfo(it) }
		return strings[R.string.crackflix_settings_of, size(memory.totalMem - memory.availMem), size(memory.totalMem)]
	}

	/** Puts the app back to how it was right after it was installed. This ends it. */
	fun eraseApp() {
		context.getSystemService<ActivityManager>()?.clearApplicationUserData()
	}

	private companion object {
		const val DesignWidth = 1920f

		val HdrNames = mapOf(
			Display.HdrCapabilities.HDR_TYPE_DOLBY_VISION to "Dolby Vision",
			Display.HdrCapabilities.HDR_TYPE_HDR10 to "HDR10",
			Display.HdrCapabilities.HDR_TYPE_HDR10_PLUS to "HDR10+",
			Display.HdrCapabilities.HDR_TYPE_HLG to "HLG",
		)
	}
}
