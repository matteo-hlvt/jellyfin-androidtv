package app.crackflix.tv.library

import app.crackflix.tv.ui.model.Art
import org.jellyfin.androidtv.util.apiclient.JellyfinImage
import org.jellyfin.androidtv.util.apiclient.getUrl
import org.jellyfin.androidtv.util.apiclient.itemBackdropImages
import org.jellyfin.androidtv.util.apiclient.itemImages
import org.jellyfin.androidtv.util.apiclient.parentBackdropImages
import org.jellyfin.androidtv.util.apiclient.parentImages
import org.jellyfin.androidtv.util.apiclient.primaryImage
import org.jellyfin.androidtv.util.apiclient.seriesPrimaryImage
import org.jellyfin.androidtv.util.apiclient.seriesThumbImage
import org.jellyfin.sdk.api.client.ApiClient
import org.jellyfin.sdk.model.api.BaseItemDto
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.BaseItemPerson
import org.jellyfin.sdk.model.api.ImageType
import org.jellyfin.sdk.model.api.UserDto

/** Finds the artwork of library items, in the sizes the screens show it. */
class ItemArt(private val api: ApiClient) {
	/** Portrait artwork. Episodes and seasons without their own use that of the series. */
	fun poster(item: BaseItemDto): Art = item.art(
		if (item.type == BaseItemKind.EPISODE) item.seriesPrimaryImage else item.itemImages[ImageType.PRIMARY] ?: item.seriesPrimaryImage,
		PosterWidth,
	)

	/** Landscape artwork: the still of an episode, or the thumb or backdrop of anything else. */
	fun landscape(item: BaseItemDto): Art = item.art(
		when (item.type) {
			BaseItemKind.EPISODE -> item.itemImages[ImageType.PRIMARY]
				?: item.parentImages[ImageType.THUMB]
				?: item.seriesThumbImage
				?: item.parentBackdropImages.firstOrNull()

			else -> item.itemImages[ImageType.THUMB]
				?: item.itemBackdropImages.firstOrNull()
				?: item.itemImages[ImageType.PRIMARY]?.takeIf { (it.aspectRatio ?: 0f) > 1f || item.type == BaseItemKind.COLLECTION_FOLDER }
				?: item.parentImages[ImageType.THUMB]
				?: item.parentBackdropImages.firstOrNull()
		},
		LandscapeWidth,
	)

	/** Transparent title artwork, that of the series for its episodes. */
	fun logo(item: BaseItemDto): Art? = item.artOrNull(item.itemImages[ImageType.LOGO] ?: item.parentImages[ImageType.LOGO], LogoWidth)

	fun backdrop(item: BaseItemDto): Art? =
		item.artOrNull(item.itemBackdropImages.firstOrNull() ?: item.parentBackdropImages.firstOrNull(), BackdropWidth)

	fun portrait(person: BaseItemPerson): Art =
		Art(url = person.primaryImage?.getUrl(api, maxWidth = PosterWidth), seed = person.name.orEmpty())

	fun portrait(user: UserDto): Art? = user.primaryImage?.let { Art(url = it.getUrl(api), seed = user.name.orEmpty()) }

	/** The logo of a network or studio. Servers keep it as either of these. */
	fun studioLogo(studio: BaseItemDto): Art? {
		val images = studio.itemImages
		return studio.artOrNull(images[ImageType.LOGO] ?: images[ImageType.THUMB] ?: images[ImageType.PRIMARY], PosterWidth)
	}

	private fun BaseItemDto.artOrNull(image: JellyfinImage?, width: Int): Art? = image?.let { art(it, width) }

	/** The fallback tint is that of the series for everything that belongs to one. */
	private fun BaseItemDto.art(image: JellyfinImage?, width: Int) =
		Art(url = image?.getUrl(api, maxWidth = width), seed = seriesName ?: name.orEmpty())

	private companion object {
		const val PosterWidth = 420
		const val LandscapeWidth = 740
		const val LogoWidth = 1000
		const val BackdropWidth = 1920
	}
}
