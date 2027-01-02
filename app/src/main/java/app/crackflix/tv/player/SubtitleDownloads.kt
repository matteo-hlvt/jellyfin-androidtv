package app.crackflix.tv.player

import app.crackflix.tv.ui.player.SettingControl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.exception.ApiClientException
import org.jellyfin.sdk.model.api.BaseItemDto

/** The list of subtitles that can be downloaded for what plays, and what happens when one is picked. */
internal class SubtitleDownloads(
	private val playback: Playback,
	private val subtitles: SubtitleSearch,
	private val mapper: PlayerMapper,
	private val scope: CoroutineScope,
	private val onChange: () -> Unit,
) {
	private var list = SettingControl.Choices()
	private var job: Job? = null
	private var isOpen = false

	/** The list is about something that was picked, until the user has closed it knowing how that ended. */
	private var isAdding = false

	/** What the list shows. Null when the profile may not add subtitles. */
	val choices: SettingControl.Choices? get() = list.takeIf { subtitles.isAllowed }

	/** Looks for subtitles, but not in the middle of adding some. An open list that asks again has shown its problem. */
	fun open() {
		if (isOpen || !isAdding) search()
		isOpen = true
	}

	fun close() {
		isOpen = false
		if (job?.isActive != true) isAdding = false
	}

	private fun search() {
		isAdding = false
		fill(onError = mapper::searchFailed) { item -> mapper.found(subtitles.search(item.id)) }
	}

	fun add(id: String) {
		isAdding = true
		fill(onError = mapper::addFailed) { item ->
			val source = playback.source ?: return@fill mapper.addFailed()
			val track = subtitles.add(item.id, source, id) ?: return@fill mapper.addedLater()
			playback.reload(track)
			isAdding = false
			SettingControl.Choices()
		}
	}

	fun clear() {
		job?.cancel()
		isAdding = false
		list = SettingControl.Choices()
	}

	/** Only what was asked for last counts. */
	private fun fill(onError: () -> SettingControl.Choices, load: suspend (BaseItemDto) -> SettingControl.Choices) {
		val item = playback.item ?: return
		job?.cancel()
		list = SettingControl.Choices(isLoading = true)
		job = scope.launch {
			list = try {
				load(item)
			} catch (_: ApiClientException) {
				onError()
			}
			onChange()
		}
	}
}
