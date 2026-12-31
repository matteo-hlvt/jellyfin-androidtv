package app.crackflix.tv.item

import app.crackflix.tv.library.audioLabel
import app.crackflix.tv.library.audioStream
import app.crackflix.tv.library.codecLabel
import app.crackflix.tv.library.dynamicRangeLabel
import app.crackflix.tv.library.resolutionLabel
import app.crackflix.tv.library.videoStream
import app.crackflix.tv.text.Strings
import app.crackflix.tv.text.dotted
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.detail.DetailSheet
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.VersionInfo
import app.crackflix.tv.ui.theme.ChipTone
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.MediaStreamType
import org.jellyfin.sdk.model.api.PlayMethod
import org.jellyfin.sdk.model.api.VideoRangeType
import org.jellyfin.sdk.model.serializer.toUUIDOrNull

/** Describes the files a title is available as. */
class VersionMapper(private val strings: Strings, private val text: ItemText) {
	/** The file that will play. */
	fun panel(details: ItemDetails): VersionInfo? {
		val item = details.shown?.takeIf { it.isAvailable } ?: return null
		val source = details.source ?: return null
		val method = details.playMethods[source.id]
		val others = versions(details).size - 1
		return VersionInfo(
			name = name(item, source),
			format = format(source, withSize = true),
			playMethod = method?.let(::label),
			playMethodTone = if (method == PlayMethod.TRANSCODE) ChipTone.Amber else ChipTone.Green,
			facts = listOfNotNull(
				audio(source)?.let { Fact(strings[R.string.crackflix_item_audio], it, CrackflixIcons.Volume2) },
				subtitles(source)?.let { Fact(strings[R.string.crackflix_item_subtitles], it, CrackflixIcons.Captions) },
				source.bitrate?.takeIf { it > 0 }?.let { Fact(strings[R.string.crackflix_item_bitrate], text.bitrate(it), CrackflixIcons.Gauge) },
				details.library?.let { Fact(strings[R.string.crackflix_item_library], it, CrackflixIcons.Server) },
				item.dateCreated?.let { Fact(strings[R.string.crackflix_item_added], text.added(it), CrackflixIcons.Calendar) },
			),
			others = if (others > 0) strings.quantity(R.plurals.crackflix_item_other_versions, others) else null,
		)
	}

	/** The picker, for a title with more than one version. */
	fun sheet(details: ItemDetails): DetailSheet.Versions? {
		val item = details.item ?: return null
		val versions = versions(details).takeIf { it.size > 1 } ?: return null
		val names = versions.map { name(item, it) }
		return DetailSheet.Versions(
			versions = versions.mapIndexed { index, source ->
				Option(
					id = source.id.orEmpty(),
					// Versions that would look the same go by the name of their file.
					label = names[index].takeIf { name -> names.count { it == name } == 1 } ?: source.name ?: names[index],
					detail = dotted(format(source, withSize = false), source.audioStream?.audioLabel),
					value = source.size?.takeIf { it > 0 }?.let(text::size),
				)
			},
			selected = details.source?.id,
		)
	}

	/** What the user can pick from: every version is an item with the id of its source. */
	private fun versions(details: ItemDetails) = details.item?.mediaSources.orEmpty().filter { it.id?.toUUIDOrNull() != null }

	/**
	 * What people would call this version: "4K Remux". The server names it after what sets its file apart from the others, or uses the
	 * whole file name when there are no others.
	 */
	private fun name(item: BaseItemDto, source: MediaSourceInfo): String {
		val given = source.name.orEmpty()
		val isFileName = given.length > MaxNameLength || simple(given).startsWith(simple(item.name.orEmpty()))
		if (given.isNotEmpty() && !isFileName) return given
		val release = Releases.firstOrNull { (pattern, _) -> pattern.containsMatchIn(given) }?.second
		return listOfNotNull(source.videoStream?.resolutionLabel, release).joinToString(" ").ifEmpty { given.ifEmpty { item.name.orEmpty() } }
	}

	/** "HEVC 10-BIT · HDR10 · 48.2 GB" */
	private fun format(source: MediaSourceInfo, withSize: Boolean): String? {
		val video = source.videoStream
		val codec = video?.codecLabel
		val depth = video?.bitDepth?.takeIf { it > StandardDepth }
		return dotted(
			(if (codec != null && depth != null) strings[R.string.crackflix_item_bits, codec, depth] else codec)?.uppercase(),
			video?.dynamicRangeLabel ?: "SDR".takeIf { video?.videoRangeType == VideoRangeType.SDR },
			source.size?.takeIf { it > 0 && withSize }?.let(text::size),
		)
	}

	/** The track that plays, and how many more there are. */
	private fun audio(source: MediaSourceInfo): String? {
		val track = source.audioStream?.audioLabel ?: return null
		return andMore(track, source.mediaStreams.orEmpty().count { it.type == MediaStreamType.AUDIO } - 1)
	}

	/** The first language, and how many more tracks there are. */
	private fun subtitles(source: MediaSourceInfo): String? {
		val tracks = source.mediaStreams.orEmpty().filter { it.type == MediaStreamType.SUBTITLE }
		val first = tracks.firstOrNull { it.index == source.defaultSubtitleStreamIndex } ?: tracks.firstOrNull() ?: return null
		val language = text.language(first.language) ?: first.displayTitle ?: first.codecLabel ?: return null
		return andMore(language, tracks.size - 1)
	}

	private fun andMore(first: String, others: Int) = if (others > 0) strings[R.string.crackflix_item_and_more, first, others] else first

	private fun label(method: PlayMethod) = strings[
		when (method) {
			PlayMethod.DIRECT_PLAY -> R.string.crackflix_item_direct_play
			PlayMethod.DIRECT_STREAM -> R.string.crackflix_item_direct_stream
			PlayMethod.TRANSCODE -> R.string.crackflix_item_transcode
		},
	]

	private fun simple(name: String) = name.filter(Char::isLetterOrDigit).lowercase()

	private companion object {
		const val MaxNameLength = 28
		const val StandardDepth = 8

		/** Where a file came from, as release names spell it. */
		val Releases = listOf(
			"remux" to "Remux",
			"web[-. ]?dl" to "WEB-DL",
			"web[-. ]?rip" to "WEBRip",
			"blu[-. ]?ray|bdrip|brrip" to "Blu-ray",
			"hdtv" to "HDTV",
			"dvd" to "DVD",
		).map { (pattern, name) -> Regex("""\b($pattern)""", RegexOption.IGNORE_CASE) to name }
	}
}
