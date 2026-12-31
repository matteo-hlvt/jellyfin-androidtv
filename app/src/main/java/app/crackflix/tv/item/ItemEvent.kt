package app.crackflix.tv.item

import app.crackflix.tv.navigation.Route
import org.jellyfin.sdk.model.api.BaseItemDto
import java.util.UUID
import kotlin.time.Duration

/** What a detail page asks of the rest of the app. */
sealed interface ItemEvent {
	/** @property from where to start. Null continues where the profile stopped watching. */
	data class Play(val id: UUID, val from: Duration? = null, val shuffle: Boolean = false) : ItemEvent

	/** Shows the trailer of [item] in another app. */
	data class ExternalTrailer(val item: BaseItemDto) : ItemEvent
	data class OpenItem(val item: BaseItemDto) : ItemEvent
	data class OpenPage(val route: Route) : ItemEvent

	/** There is no page for the item [id] here. */
	data class OpenOriginal(val id: UUID) : ItemEvent
	data class Confirm(val message: String) : ItemEvent
	data class Fail(val message: Int) : ItemEvent

	/** The item is gone, and the page with it. */
	data object Leave : ItemEvent
}
