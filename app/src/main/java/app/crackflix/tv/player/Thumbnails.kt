package app.crackflix.tv.player

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.crackflix.tv.ui.player.SeekThumbnail
import coil3.ImageLoader
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.bitmapConfig
import coil3.request.maxBitmapSize
import coil3.size.Dimension
import coil3.size.Size
import coil3.toBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.api.client.extensions.trickplayApi
import org.jellyfin.sdk.api.client.util.AuthorizationHeaderBuilder
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.MediaSourceInfo
import org.jellyfin.sdk.model.api.TrickplayInfoDto
import org.jellyfin.sdk.model.serializer.toUUIDOrNull
import java.util.UUID

/**
 * Small pictures of a video for the scrubber. The server keeps them as sheets of many at once; [load] fetches one of these.
 */
class Thumbnails(
	private val info: TrickplayInfoDto,
	private val scope: CoroutineScope,
	private val load: suspend (sheet: Int) -> ImageBitmap?,
) {
	private val sheets = mutableStateMapOf<Int, ImageBitmap>()

	/** The sheets in memory, the one that was needed last at the end. */
	private val recent = ArrayDeque<Int>()
	private var loading: Pair<Int, Job>? = null

	/** Sheets the server does not hand out. Asking again with every step on the scrubber would only keep it busy. */
	private val missing = mutableSetOf<Int>()

	/**
	 * The picture for [position] in milliseconds. Null while its sheet loads, which is started here; whoever reads this is told when it
	 * arrives.
	 */
	fun at(position: Long): SeekThumbnail? {
		if (info.interval <= 0 || info.thumbnailCount <= 0) return null
		val number = (position / info.interval).toInt().coerceIn(0, info.thumbnailCount - 1)
		val perSheet = (info.tileWidth * info.tileHeight).coerceAtLeast(1)
		val sheet = sheets[number / perSheet]
		if (sheet == null) request(number / perSheet) else touch(number / perSheet)

		val place = number % perSheet
		val offset = IntOffset(place % info.tileWidth * info.width, place / info.tileWidth * info.height)
		return sheet?.let { SeekThumbnail(it, offset, IntSize(info.width, info.height)) }
	}

	private fun request(sheet: Int) {
		if (sheet in missing || loading?.let { (number, job) -> number == sheet && job.isActive } == true) return
		// The user has moved on from a sheet that is still loading.
		loading?.second?.cancel()
		val job = scope.launch(start = CoroutineStart.LAZY) {
			val picture = load(sheet)
			if (picture == null) {
				missing += sheet
				return@launch
			}
			sheets[sheet] = picture
			touch(sheet)
			while (recent.size > MaxSheets) sheets -= recent.removeFirst()
		}
		loading = sheet to job
		job.start()
	}

	private fun touch(sheet: Int) {
		if (recent.lastOrNull() == sheet) return
		recent -= sheet
		recent += sheet
	}

	companion object {
		/** A sheet takes about ten megabytes and covers a quarter of an hour. */
		private const val MaxSheets = 3

		/** Wide enough for the frame above the scrubber. */
		private const val MinWidth = 240

		/** The pictures of [source], or null when the server has not made any. */
		fun infoOf(item: BaseItemDto, source: MediaSourceInfo): TrickplayInfoDto? {
			val sizes = item.trickplay?.get(source.id)?.values.orEmpty().sortedBy { it.width }
			return sizes.firstOrNull { it.width >= MinWidth } ?: sizes.lastOrNull()
		}
	}
}

/** Where the pictures above the scrubber come from. */
fun interface ThumbnailSource {
	/** The pictures of [source], or null when it has none. */
	fun thumbnails(item: BaseItemDto, source: MediaSourceInfo, scope: CoroutineScope): Thumbnails?
}

class JellyfinThumbnailSource(
	private val context: Context,
	private val api: ApiClient,
	private val images: ImageLoader,
) : ThumbnailSource {
	override fun thumbnails(item: BaseItemDto, source: MediaSourceInfo, scope: CoroutineScope): Thumbnails? {
		val info = Thumbnails.infoOf(item, source) ?: return null
		val sourceId = source.id?.toUUIDOrNull() ?: return null
		return Thumbnails(info, scope) { sheet -> load(item.id, sourceId, info.width, sheet) }
	}

	private suspend fun load(item: UUID, source: UUID, width: Int, sheet: Int): ImageBitmap? {
		val request = ImageRequest.Builder(context)
			.data(api.trickplayApi.getTrickplayTileImageUrl(itemId = item, width = width, index = sheet, mediaSourceId = source))
			.httpHeaders(NetworkHeaders.Builder().set("Authorization", authorization()).build())
			.size(Size.ORIGINAL)
			.maxBitmapSize(Size(Dimension.Undefined, Dimension.Undefined))
			.bitmapConfig(Bitmap.Config.RGB_565)
			// The sheets would push every poster out of the memory cache.
			.memoryCachePolicy(CachePolicy.DISABLED)
			.build()
		return (images.execute(request) as? SuccessResult)?.image?.toBitmap()?.asImageBitmap()
	}

	private fun authorization() = AuthorizationHeaderBuilder.buildHeader(
		api.clientInfo.name,
		api.clientInfo.version,
		api.deviceInfo.id,
		api.deviceInfo.name,
		api.accessToken,
	)
}
