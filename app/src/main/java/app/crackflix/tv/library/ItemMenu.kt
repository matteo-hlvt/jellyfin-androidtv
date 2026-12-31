package app.crackflix.tv.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import app.crackflix.tv.AppActions
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.icon.CrackflixIcons
import org.jellyfin.androidtv.R
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.koin.compose.koinInject
import kotlin.time.Duration

/**
 * The menu behind a long press on a card.
 *
 * @param onChange something about the item has changed, so what shows it has to be loaded again.
 */
@Composable
fun ItemMenu(item: BaseItemDto, actions: AppActions, onChange: () -> Unit, onDismiss: () -> Unit) {
	val strings = koinInject<Strings>()
	val text = koinInject<MediaText>()
	val changes = koinInject<ItemChanges>()
	val options = remember(item) { itemOptions(item, strings, text) }
	OptionSheet(
		title = item.name.orEmpty(),
		kicker = item.seriesName?.takeIf { item.type == BaseItemKind.EPISODE },
		options = options,
		onDismiss = onDismiss,
		onSelect = { option ->
			onDismiss()
			when (option) {
				ItemOption.Play -> actions.play(item.id)
				ItemOption.StartOver -> actions.play(item.id, from = Duration.ZERO)
				ItemOption.Details -> actions.open(item)
				ItemOption.Watched -> actions.change(changes, onChange) {
					val isWatched = item.userData?.played != true
					val message = if (isWatched) R.string.crackflix_marked_watched else R.string.crackflix_marked_unwatched
					message.takeIf { setWatched(item.id, isWatched) }
				}
				ItemOption.Favorite -> actions.toggleFavorite(item, changes, onChange)
			}
		},
	)
}

/** Adds [item] to the favorites of the profile, or takes it out. */
fun AppActions.toggleFavorite(item: BaseItemDto, changes: ItemChanges, onChange: () -> Unit) = change(changes, onChange) {
	val isFavorite = item.userData?.isFavorite != true
	val message = if (isFavorite) R.string.crackflix_favorite_added else R.string.crackflix_favorite_removed
	message.takeIf { setFavorite(item.id, isFavorite) }
}

/** Ids of the options in an [ItemMenu]. */
object ItemOption {
	const val Play = "play"
	const val StartOver = "start-over"
	const val Details = "details"
	const val Watched = "watched"
	const val Favorite = "favorite"
}

/** What can be done with a movie, series, season or episode. */
fun itemOptions(item: BaseItemDto, strings: Strings, text: MediaText): List<Option> {
	val left = item.remaining
	val isWatched = item.userData?.played == true
	val isFavorite = item.userData?.isFavorite == true
	return listOfNotNull(
		Option(
			ItemOption.Play,
			strings[if (left != null) R.string.crackflix_resume else R.string.crackflix_play],
			value = left?.let(text::timeLeft),
			icon = CrackflixIcons.Play,
		),
		Option(ItemOption.StartOver, strings[R.string.crackflix_start_over], icon = CrackflixIcons.RotateCcw).takeIf { left != null },
		Option(ItemOption.Details, strings[R.string.crackflix_details], icon = CrackflixIcons.Info),
		Option(
			ItemOption.Watched,
			strings[if (isWatched) R.string.crackflix_mark_unwatched else R.string.crackflix_mark_watched],
			icon = if (isWatched) CrackflixIcons.EyeOff else CrackflixIcons.Check,
		),
		Option(
			ItemOption.Favorite,
			strings[if (isFavorite) R.string.crackflix_remove_favorite else R.string.crackflix_add_favorite],
			icon = if (isFavorite) CrackflixIcons.HeartOff else CrackflixIcons.Heart,
		),
	)
}
