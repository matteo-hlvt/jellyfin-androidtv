package app.crackflix.tv.navigation

import app.crackflix.tv.episode
import app.crackflix.tv.id
import app.crackflix.tv.item
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import org.jellyfin.androidtv.ui.itemdetail.FullDetailsFragment
import org.jellyfin.sdk.model.api.BaseItemKind
import org.jellyfin.sdk.model.api.CollectionType

class OpeningTests : FunSpec({
	beforeSpec { stubBundles() }

	test("movies, series, episodes and people have our own pages") {
		listOf(BaseItemKind.MOVIE, BaseItemKind.SERIES, BaseItemKind.PERSON).forEach { kind ->
			openingOf(item(1, kind)) shouldBe Opening.Page(Route.Item(id(1), kind))
		}
		openingOf(episode(2, series = 9, season = 1, episode = 3)) shouldBe Opening.Page(Route.Item(id(2), BaseItemKind.EPISODE))
	}

	test("a season opens its series on that season") {
		openingOf(item(3, BaseItemKind.SEASON).copy(seriesId = id(9))) shouldBe
			Opening.Page(Route.Item(id(9), BaseItemKind.SERIES, season = id(3)))
	}

	test("a collection and one of several libraries show what is in them") {
		openingOf(item(4, BaseItemKind.BOX_SET, "Trilogy")) shouldBe Opening.Page(Route.Item(id(4), BaseItemKind.BOX_SET))
		openingOf(item(5, BaseItemKind.COLLECTION_FOLDER, "Kids", CollectionType.TVSHOWS)) shouldBe
			Opening.Page(Route.Category(LibraryKind.Shows, CategoryKind.Library, id(5), "Kids"))
	}

	test("music, photos and folders open on the screens of the original client") {
		listOf(
			item(6, BaseItemKind.COLLECTION_FOLDER, collectionType = CollectionType.MUSIC),
			item(6, BaseItemKind.COLLECTION_FOLDER, collectionType = CollectionType.LIVETV),
			item(6, BaseItemKind.COLLECTION_FOLDER),
			item(6, BaseItemKind.MUSIC_ALBUM),
			item(6, BaseItemKind.MUSIC_ARTIST),
			item(6, BaseItemKind.PLAYLIST),
			item(6, BaseItemKind.PHOTO),
			item(6, BaseItemKind.PROGRAM).copy(channelId = id(7)),
			item(6, BaseItemKind.SEASON),
			item(6, BaseItemKind.VIDEO),
		).forEach { openingOf(it).shouldBeInstanceOf<Opening.Original>() }
	}

	test("an artist has a page, although it is a folder too") {
		openingOf(item(6, BaseItemKind.MUSIC_ARTIST).copy(isFolder = true))
			.shouldBeInstanceOf<Opening.Original>().destination.fragment shouldBe FullDetailsFragment::class
	}

	test("songs and channels play") {
		openingOf(item(7, BaseItemKind.AUDIO)) shouldBe Opening.Play
		openingOf(item(7, BaseItemKind.TV_CHANNEL)) shouldBe Opening.Play
	}
})
