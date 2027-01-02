package app.crackflix.tv.settings

import androidx.media3.common.MediaLibraryInfo
import androidx.media3.common.util.UnstableApi
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.settings.ChangeKind
import app.crackflix.tv.ui.settings.ChangesBlock
import app.crackflix.tv.ui.settings.FactsBlock
import app.crackflix.tv.ui.settings.SettingsFact
import app.crackflix.tv.ui.settings.SettingsSectionId
import app.crackflix.tv.ui.settings.UpdateAction
import app.crackflix.tv.ui.settings.UpdateBlock
import app.crackflix.tv.ui.settings.UpdateStatus
import app.crackflix.tv.update.Release
import app.crackflix.tv.update.UpdatePreferences
import app.crackflix.tv.update.UpdateProblem
import app.crackflix.tv.update.UpdateRepository
import app.crackflix.tv.update.UpdateState
import org.jellyfin.androidtv.R
import org.jellyfin.androidtv.auth.repository.ServerRepository
import app.crackflix.tv.ui.settings.SettingsChange as VersionChange

/** Which version this is, and what to do about a newer one. */
internal class UpdateSettings(
	private val servers: ServerRepository,
	private val television: Television,
	private val updates: UpdateRepository,
	private val preferences: UpdatePreferences,
) : SettingsPart {
	override val id = SettingsSectionId.Update

	/** Whether the user asked for the download that is running, and waits for it here. */
	private var installAfterDownload: Release? = null

	private val UpdateState.release: Release?
		get() = when (this) {
			is UpdateState.Available -> release
			is UpdateState.Downloading -> release
			is UpdateState.Ready -> release
			is UpdateState.Installing -> release
			is UpdateState.Failed -> release
			UpdateState.Unknown, UpdateState.Checking, UpdateState.UpToDate -> null
		}

	override fun SettingsContent.describe() {
		val state = updates.state.value
		header = UpdateBlock("update", if (updates.isAvailable) statusOf(state) else manual())
		if (updates.isAvailable) updateControls(state)
		endGroup(R.string.crackflix_settings_components) { add(components()) }
		about(television)
	}

	private fun SettingsContent.updateControls(state: UpdateState) {
		if (state is UpdateState.Ready || (state is UpdateState.Available && !state.isSkipped)) badge = 1
		onUpdate = ::onUpdate

		val release = state.release
		val changes = release?.changes.orEmpty()
		if (release != null && changes.isNotEmpty()) {
			group(strings[R.string.crackflix_settings_whats_new, release.versionName]) {
				add(ChangesBlock("changes", changes.map { VersionChange(kindOf(it), it.text) }))
			}
		}
		endGroup(R.string.crackflix_settings_update_preferences) {
			toggle(
				"update-automatic",
				StoredValue(
					default = UpdatePreferences.automatic.defaultValue,
					read = { preferences[UpdatePreferences.automatic] },
					write = {
						preferences[UpdatePreferences.automatic] = it
						updates.downloadAutomatically()
					},
				),
				R.string.crackflix_settings_update_automatic,
				R.string.crackflix_settings_update_automatic_detail,
			)
			action(
				"update-check",
				R.string.crackflix_settings_update_look,
				updates.checkedAt?.let { strings[R.string.crackflix_settings_update_checked, television.dateAndTime(it)] },
				CrackflixIcons.RefreshCw,
			) { updates.check() }
		}
	}

	override suspend fun load(update: () -> Unit) {
		if (!updates.isAvailable) return
		installAfterDownload = null
		if (updates.state.value == UpdateState.Unknown) updates.check()
		updates.state.collect { state ->
			val requested = installAfterDownload
			if (state !is UpdateState.Downloading) installAfterDownload = null
			if (state is UpdateState.Ready && state.release == requested) updates.install()
			update()
		}
	}

	private fun onUpdate(action: UpdateAction): Unit = when (action) {
		UpdateAction.Skip -> updates.skip()
		UpdateAction.Download -> {
			installAfterDownload = (updates.state.value as? UpdateState.Available)?.release
			installAfterDownload?.let(updates::defer)
			updates.download()
		}
		UpdateAction.Cancel -> {
			installAfterDownload = null
			updates.cancel()
		}
		UpdateAction.Install -> updates.install()
		UpdateAction.Check, UpdateAction.Retry -> updates.check()
	}

	private fun SettingsContent.manual() = UpdateStatus.Unavailable(television.version, listOf(installedOn()))

	private fun SettingsContent.installedOn() = strings[R.string.crackflix_settings_installed_on, television.installedOn]

	private fun SettingsContent.statusOf(state: UpdateState): UpdateStatus = when (state) {
		UpdateState.Unknown, UpdateState.Checking -> UpdateStatus.Checking(listOf(installedVersion()))
		UpdateState.UpToDate -> UpdateStatus.UpToDate(television.version, listOf(installedOn()))
		is UpdateState.Available -> UpdateStatus.Available(state.release.versionName, factsOf(state.release), canSkip = !state.isSkipped)
		is UpdateState.Downloading -> UpdateStatus.Downloading(
			state.release.versionName,
			state.received.toFloat() / state.release.size,
			listOf(strings[R.string.crackflix_settings_of, television.size(state.received), television.size(state.release.size)]),
		)
		is UpdateState.Ready -> UpdateStatus.Ready(state.release.versionName, factsOf(state.release))
		is UpdateState.Installing -> UpdateStatus.Installing(state.release.versionName, factsOf(state.release))
		is UpdateState.Failed -> UpdateStatus.Failed(
			strings[
				when (state.problem) {
					UpdateProblem.Unreachable -> R.string.crackflix_settings_update_unreachable
					UpdateProblem.Interrupted -> R.string.crackflix_settings_update_interrupted
					UpdateProblem.Damaged -> R.string.crackflix_settings_update_damaged
					UpdateProblem.Refused -> R.string.crackflix_settings_update_refused
				},
			],
		)
	}

	private fun SettingsContent.installedVersion() = strings[R.string.crackflix_settings_update_installed, television.version]

	private fun SettingsContent.factsOf(release: Release) =
		listOfNotNull(release.published?.let(television::day), television.size(release.size), installedVersion())

	private fun kindOf(change: Release.Change) = when (change.kind) {
		"performance" -> ChangeKind.Performance
		"fix" -> ChangeKind.Fix
		else -> ChangeKind.New
	}

	@androidx.annotation.OptIn(UnstableApi::class)
	private fun SettingsContent.components(): FactsBlock {
		val server = servers.currentServer.value
		return FactsBlock(
			"components",
			listOfNotNull(
				server?.version?.let { SettingsFact(strings[R.string.crackflix_settings_component_server], it, isGood = server.versionSupported) },
				SettingsFact(strings[R.string.crackflix_settings_component_made_for], ServerRepository.recommendedServerVersion.toString()),
				SettingsFact(strings[R.string.crackflix_settings_component_player], MediaLibraryInfo.VERSION),
			),
		)
	}
}
