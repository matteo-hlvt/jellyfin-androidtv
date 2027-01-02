package app.crackflix.tv.ui.model

import androidx.compose.runtime.Immutable
import kotlin.math.absoluteValue

/**
 * A picture and what to show without it. Until [url] has loaded, or when there is none, the surface is filled with a dark tint
 * whose hue comes from [seed], so an item keeps its colour everywhere it appears.
 */
@Immutable
data class Art(
	val url: String? = null,
	/** Stable text the fallback tint is derived from, normally the title. */
	val seed: String = "",
	/** Request headers for servers that do not serve the picture anonymously. */
	val headers: Map<String, String> = emptyMap(),
	/** Hue of the fallback tint, 0 to 359. */
	val hue: Int = seed.hashCode().absoluteValue % 360,
)
