package app.crackflix.tv.item

import app.crackflix.tv.library.MediaMapper
import app.crackflix.tv.library.premiereDay
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.detail.DetailSheet
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.theme.ChipTone
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson

/** What the pages have in common: their buttons, the sheets behind those, and the rows about people and related titles. */
class ItemPartsMapper(
	private val mapper: MediaMapper,
	private val versions: VersionMapper,
	private val itemText: ItemText,
	private val text: MediaText,
	private val strings: Strings,
) {
	fun primary(label: String) = DetailAction(ItemAction.Play, label, CrackflixIcons.Play, DetailAction.Style.Primary, isIconFilled = true)

	/** Play or resume, and starting over when there is something to resume. Nothing for an item without a file. */
	fun playActions(details: ItemDetails, play: String): List<DetailAction> {
		if (details.shown?.isAvailable != true) return emptyList()
		val left = details.remaining ?: return listOf(primary(play))
		return listOf(
			primary(strings[R.string.crackflix_item_resume, text.timeLeft(left)]),
			DetailAction(ItemAction.Restart, strings[R.string.crackflix_item_restart], CrackflixIcons.RotateCcw),
		)
	}

	fun trailer(details: ItemDetails): DetailAction? {
		val hasLocal = details.trailers?.isNotEmpty() ?: ((details.item?.localTrailerCount ?: 0) > 0)
		if (!hasLocal && !details.hasExternalTrailer) return null
		val label = strings[R.string.crackflix_item_trailer]
		return DetailAction(ItemAction.Trailer, label, CrackflixIcons.Clapperboard, DetailAction.Style.Secondary)
	}

	/** Watched and favorite. An episode that cannot be played cannot be watched either. */
	fun stateActions(item: BaseItemDto, withLabel: Boolean = false): List<DetailAction> {
		val data = item.userData ?: return emptyList()
		val watched = DetailAction(
			id = ItemAction.Watched,
			label = strings[
				when {
					withLabel && data.played -> R.string.crackflix_watched
					withLabel -> R.string.crackflix_item_mark_watched_short
					data.played -> R.string.crackflix_item_mark_unwatched
					else -> R.string.crackflix_item_mark_watched
				},
			],
			icon = CrackflixIcons.Check,
			style = if (withLabel) DetailAction.Style.Secondary else DetailAction.Style.Icon,
			active = ChipTone.Green.takeIf { data.played },
		)
		return listOfNotNull(watched.takeIf { item.isAvailable }, favorite(data.isFavorite))
	}

	fun favorite(isFavorite: Boolean, withLabel: Boolean = false) = DetailAction(
		id = ItemAction.Favorite,
		label = strings[
			when {
				withLabel -> R.string.crackflix_item_favorite
				isFavorite -> R.string.crackflix_item_favorite_remove
				else -> R.string.crackflix_item_favorite_add
			},
		],
		icon = CrackflixIcons.Heart,
		style = if (withLabel) DetailAction.Style.Secondary else DetailAction.Style.Icon,
		active = ChipTone.Pink.takeIf { isFavorite },
		isIconFilled = isFavorite,
	)

	/** The playlist button, and the menu when it would have something in it. */
	fun moreActions(details: ItemDetails, menu: List<Option>, canCollect: Boolean = details.shown?.isAvailable == true) = listOfNotNull(
		DetailAction(ItemAction.Playlist, strings[R.string.crackflix_item_playlist], CrackflixIcons.ListPlus).takeIf { canCollect },
		DetailAction(
			ItemAction.More,
			strings[R.string.crackflix_item_more],
			if (details.kind == BaseItemKind.EPISODE) CrackflixIcons.EllipsisVertical else CrackflixIcons.Ellipsis,
		)
			.takeIf { menu.isNotEmpty() || details.shown?.canDelete == true },
	)

	fun versionsOption(details: ItemDetails): List<Option> = listOfNotNull(
		versions.sheet(details)?.let {
			Option(ItemAction.Versions, strings[R.string.crackflix_item_choose_version], icon = CrackflixIcons.Layers, hasMore = true)
		},
	)

	/** Everything the buttons of a page and the options in its [menu] can open. */
	fun sheets(details: ItemDetails, menu: List<Option>, canCollect: Boolean = details.shown?.isAvailable == true): Map<String, DetailSheet> {
		val delete = Option(ItemAction.Delete, strings[R.string.crackflix_item_delete], icon = CrackflixIcons.Trash2)
		return listOfNotNull(
			versions.sheet(details)?.let { ItemAction.Versions to it },
			details.trailers?.takeIf { it.size > 1 }?.let { ItemAction.Trailer to trailers(it) },
			(ItemAction.Playlist to playlists(details.playlists)).takeIf { canCollect },
			ItemAction.More to DetailSheet.Menu(menu + listOfNotNull(delete.takeIf { details.shown?.canDelete == true })),
			details.shown?.takeIf { it.canDelete == true }?.let { ItemAction.Delete to confirmDelete(details, it) },
		).toMap()
	}

	private fun trailers(trailers: List<BaseItemDto>) = DetailSheet.Trailers(
		trailers.map { Option(it.id.toString(), it.name.orEmpty(), value = it.trailerLength(), icon = CrackflixIcons.Clapperboard) },
	)

	private fun playlists(part: PlaylistsPart) = DetailSheet.Playlists(
		playlists = part.items?.map { playlist ->
			Option(playlist.id.toString(), playlist.name.orEmpty(), value = playlist.childCount?.let(text::items), icon = CrackflixIcons.ListVideo)
		},
		hasFailed = part.hasFailed,
	)

	/**
	 * Says what will be gone. For a movie in a folder of its own, as most are, the server deletes that folder with every version in it,
	 * no matter which one was chosen. It does not say where a movie is.
	 */
	private fun confirmDelete(details: ItemDetails, item: BaseItemDto) = DetailSheet.Confirm(
		title = strings[R.string.crackflix_item_delete_title, item.name.orEmpty()],
		message = strings[
			when {
				item.type == BaseItemKind.BOX_SET -> R.string.crackflix_item_delete_collection_message
				item.type == BaseItemKind.MOVIE && versions.sheet(details) != null -> R.string.crackflix_item_delete_versions_message
				else -> R.string.crackflix_item_delete_message
			},
		],
		confirm = strings[R.string.crackflix_item_delete_confirm],
	)

	/** Everybody once, with everything they did. */
	fun cast(people: List<BaseItemPerson>?): MediaRow {
		val cards = people.orEmpty().groupBy { it.id }.values.map { credits ->
			val roles = credits.mapNotNull { credit -> credit.role?.takeIf { it.isNotBlank() } ?: itemText.role(credit.type) }.distinct()
			mapper.castMember(credits.first()).copy(meta = roles.joinToString(", ").ifEmpty { null })
		}
		return MediaRow(
			id = ItemRow.Cast,
			title = strings[R.string.crackflix_item_cast],
			detail = strings.quantity(R.plurals.crackflix_item_people_count, cards.size),
			style = RowStyle.Cast,
			cards = cards,
		)
	}

	fun extras(details: ItemDetails) = MediaRow(
		id = ItemRow.Extras,
		title = strings[R.string.crackflix_item_extras],
		style = RowStyle.Landscape,
		cards = details.extras.orEmpty().distinctBy { it.id }.map { mapper.landscape(it) },
		isLoading = details.extras == null && details.item?.hasExtras == true,
	)

	fun similar(details: ItemDetails) = MediaRow(
		id = ItemRow.Similar,
		title = strings[R.string.crackflix_item_similar],
		detail = strings[R.string.crackflix_item_similar_detail],
		cards = details.similar.orEmpty().distinctBy { it.id }.map { mapper.poster(it) },
		isLoading = details.similar == null,
	)

	/** Why an episode cannot be played: "Airs 23 May 2026" or "Missing". Null when it can. */
	fun unavailable(episode: BaseItemDto): String? {
		if (!episode.isVirtual) return null
		val airs = episode.premiereDay ?: return strings[R.string.crackflix_item_missing]
		return if (airs >= itemText.today) strings[R.string.crackflix_item_airs, text.date(airs)] else strings[R.string.crackflix_item_missing]
	}
}

private const val TicksPerSecond = 10_000_000L
private const val SecondsPerMinute = 60

private fun BaseItemDto.trailerLength() = runTimeTicks?.let { ticks ->
	val seconds = ticks / TicksPerSecond
	"%d:%02d".format(seconds / SecondsPerMinute, seconds % SecondsPerMinute)
}
