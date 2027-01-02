package app.crackflix.tv.seerr

/**
 * Addresses of images on TMDB's public image server for the paths Seerr returns. If Seerr takes its series from TVDB, episodes come
 * with a full address on TVDB's image server instead, which stays as it is, whatever the size.
 * They are plain picture addresses: load them without any cookie or header of Seerr.
 */
object TmdbImages {
	enum class Poster(internal val size: String) { W185("w185"), W342("w342"), W500("w500"), W780("w780"), ORIGINAL("original") }
	enum class Backdrop(internal val size: String) { W780("w780"), W1280("w1280"), ORIGINAL("original") }
	enum class Portrait(internal val size: String) { W185("w185"), H632("h632"), ORIGINAL("original") }
	enum class Still(internal val size: String) { W185("w185"), W300("w300"), ORIGINAL("original") }
	enum class Logo(internal val size: String) { W154("w154"), W300("w300"), W500("w500"), ORIGINAL("original") }

	fun poster(path: String?, size: Poster = Poster.W342): String? = url(path, size.size)
	fun backdrop(path: String?, size: Backdrop = Backdrop.W1280): String? = url(path, size.size)
	fun portrait(path: String?, size: Portrait = Portrait.W185): String? = url(path, size.size)
	fun still(path: String?, size: Still = Still.W300): String? = url(path, size.size)
	fun logo(path: String?, size: Logo = Logo.W300): String? = url(path, size.size)

	private val imagePath = Regex("""/[A-Za-z0-9_-]+\.[A-Za-z0-9]+""")

	private val tvdbAddress = Regex("""https://artworks\.thetvdb\.com(/[A-Za-z0-9_-]+)+\.[A-Za-z0-9]+""")

	/** Null for anything else, so a manipulated path cannot point elsewhere. */
	private fun url(path: String?, size: String): String? = when {
		path == null -> null
		imagePath.matches(path) -> "https://image.tmdb.org/t/p/$size$path"
		tvdbAddress.matches(path) -> path
		else -> null
	}
}
