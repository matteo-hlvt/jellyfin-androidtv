package app.crackflix.tv.update

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.io.IOException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Where the app stands with updates. */
sealed interface UpdateState {
	/** Nobody has looked yet. */
	data object Unknown : UpdateState
	data object Checking : UpdateState
	data object UpToDate : UpdateState
	data class Available(val release: Release, val isSkipped: Boolean) : UpdateState
	data class Downloading(val release: Release, val received: Long) : UpdateState

	/** Downloaded and checked. */
	data class Ready(val release: Release) : UpdateState
	data class Installing(val release: Release) : UpdateState

	/** @property release the version this was about, or null when not even that is known. */
	data class Failed(val problem: UpdateProblem, val release: Release? = null) : UpdateState
}

enum class UpdateProblem {
	/** The server cannot be reached, or does not say anything useful. */
	Unreachable,

	/** The download stopped. */
	Interrupted,

	/** The download is not what the server described. */
	Damaged,

	/** This version cannot replace the installed one. */
	Refused,
}

/** The version that is running. */
data class InstalledVersion(val code: Int, val name: String, val applicationId: String)

/** Looks for newer versions of the app, downloads them and has them installed. Without a [server] it does nothing. */
class UpdateRepository(
	private val server: UpdateServer?,
	private val folder: File,
	private val installed: InstalledVersion,
	private val preferences: UpdatePreferences,
	private val installer: UpdateInstaller,
	private val scope: CoroutineScope,
	private val now: () -> Long = System::currentTimeMillis,
) {
	private val _state = MutableStateFlow<UpdateState>(UpdateState.Unknown)
	val state: StateFlow<UpdateState> = _state.asStateFlow()

	val isAvailable: Boolean get() = server != null

	/** When the server last answered, in milliseconds since 1970. Null when it never did. */
	val checkedAt: Long? get() = preferences[UpdatePreferences.checked].takeIf { it > 0 }

	private var job: Job? = null

	private fun isDue(interval: Duration): Boolean =
		checkedAt?.let { now() - it !in 0 until interval.inWholeMilliseconds } ?: true

	/** Use the same single check as the foreground, but keep the worker alive until the download finishes. */
	internal suspend fun checkOnSchedule() = withContext(Dispatchers.Main.immediate) {
		// Startup schedules the first tick before the foreground check finishes. Allow a little
		// overlap so a few seconds of startup time cannot make us miss an entire six-hour cycle.
		if (isDue(CheckInterval - LookInterval)) startCheck(this)
	}

	/** Looks for updates now and then, for as long as the app is on the screen. */
	suspend fun keepLooking() {
		if (server == null) return
		// Whoever turned Android's question down with the Home key never answered it.
		if (_state.value is UpdateState.Installing) {
			delay(InstallPatience)
			(_state.value as? UpdateState.Installing)?.let { installing ->
				job?.cancelAndJoin()
				_state.value = UpdateState.Ready(installing.release)
			}
		}
		while (true) {
			if (_state.value == UpdateState.Unknown || isDue(CheckInterval)) check()
			delay(LookInterval)
		}
	}

	/** Asks the server which version is the newest. What is already under way goes on. */
	fun check() = startCheck(scope)

	private fun startCheck(owner: CoroutineScope) {
		if (server == null || job?.isActive == true) return
		job = owner.launch {
			val before = _state.value
			_state.value = UpdateState.Checking
			try {
				val release = server.latest()
				val found = stateOf(release)
				preferences[UpdatePreferences.checked] = now()
				if (found is UpdateState.Available && !found.isSkipped && preferences[UpdatePreferences.automatic]) {
					fetch(found.release)
				} else {
					_state.value = found
				}
			} catch (error: CancellationException) {
				// WorkManager can stop us on network loss. Never leave the UI stuck on Checking or Downloading.
				val download = _state.value as? UpdateState.Downloading
				_state.value = if (download != null) UpdateState.Available(download.release, isSkipped = false) else before
				throw error
			} catch (error: IOException) {
				Timber.w(error, "Unable to look for updates")
				// What is on this television can be installed without the server.
				_state.value = before as? UpdateState.Ready ?: UpdateState.Failed(UpdateProblem.Unreachable)
			}
		}
	}

	private suspend fun stateOf(release: Release): UpdateState = withContext(Dispatchers.IO) {
		val apk = fileOf(release)
		val isNewer = release.versionCode > installed.code
		folder.listFiles()?.forEach { if (!isNewer || it != apk) it.delete() }
		when {
			!isNewer -> UpdateState.UpToDate
			release.applicationId != installed.applicationId -> UpdateState.Failed(UpdateProblem.Refused, release)
			apk.isApkOf(release) -> UpdateState.Ready(release)
			else -> UpdateState.Available(release, isSkipped = preferences[UpdatePreferences.skipped] == release.versionCode)
		}
	}

	/** Downloads the version that was found. */
	fun download() {
		val release = (_state.value as? UpdateState.Available)?.release ?: return
		if (job?.isActive == true) return
		job = scope.launch { fetch(release) }
	}

	/** Starts the download that was not started by itself, such as after this was switched on. */
	fun downloadAutomatically() {
		val found = _state.value as? UpdateState.Available ?: return
		if (found.isSkipped || !preferences[UpdatePreferences.automatic] || job?.isActive == true) return
		job = scope.launch { fetch(found.release) }
	}

	private suspend fun fetch(release: Release) {
		_state.value = UpdateState.Downloading(release, 0)
		var shown = 0L
		_state.value = try {
			withContext(Dispatchers.IO) { folder.mkdirs() }
			server!!.download(release, fileOf(release)) { received ->
				// Once per percent is enough to see it move.
				if (received - shown >= release.size / 100) {
					shown = received
					_state.value = UpdateState.Downloading(release, received)
				}
			}
			UpdateState.Ready(release)
		} catch (error: DamagedDownloadException) {
			Timber.e(error)
			UpdateState.Failed(UpdateProblem.Damaged, release)
		} catch (error: IOException) {
			Timber.w(error, "Unable to download the update")
			UpdateState.Failed(UpdateProblem.Interrupted, release)
		}
	}

	fun cancel() {
		val release = (_state.value as? UpdateState.Downloading)?.release ?: return
		defer(release)
		val running = job
		job = scope.launch {
			running?.cancelAndJoin()
			_state.value = UpdateState.Available(release, isSkipped = false)
		}
	}

	fun install() {
		val release = (_state.value as? UpdateState.Ready)?.release ?: return
		defer(release)
		_state.value = UpdateState.Installing(release)
		val earlier = job
		job = scope.launch {
			// The download may just be putting its things away.
			earlier?.join()
			_state.value = when (installer.install(fileOf(release), release)) {
				UpdateInstaller.Outcome.Installed -> UpdateState.UpToDate
				UpdateInstaller.Outcome.Cancelled -> UpdateState.Ready(release)
				UpdateInstaller.Outcome.Refused -> UpdateState.Failed(UpdateProblem.Refused, release)
			}
		}
	}

	/** Never mentions the version that was found again. It can still be installed. */
	fun skip() {
		val release = (_state.value as? UpdateState.Available)?.release ?: return
		preferences[UpdatePreferences.skipped] = release.versionCode
		_state.value = UpdateState.Available(release, isSkipped = true)
	}

	/** Later lasts one check interval, even if Android restarts the app. A newer release can still appear. */
	fun defer(release: Release) {
		preferences[UpdatePreferences.deferred] = release.versionCode
		preferences[UpdatePreferences.deferredAt] = now()
	}

	fun shouldPrompt(release: Release): Boolean =
		preferences[UpdatePreferences.skipped] != release.versionCode &&
			(preferences[UpdatePreferences.deferred] != release.versionCode ||
				now() - preferences[UpdatePreferences.deferredAt] !in 0 until CheckInterval.inWholeMilliseconds)

	private fun fileOf(release: Release) = File(folder, "${release.versionCode}.apk")

	private companion object {
		val LookInterval = 15.minutes
		val InstallPatience = 60.seconds
	}
}
