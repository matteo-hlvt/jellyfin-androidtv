package app.crackflix.tv.di

import app.crackflix.tv.player.JellyfinSubtitleSearch
import app.crackflix.tv.player.JellyfinThumbnailSource
import app.crackflix.tv.player.PlayerMapper
import app.crackflix.tv.player.PlayerPreferences
import app.crackflix.tv.player.StoredPlayerPreferences
import app.crackflix.tv.player.SubtitleSearch
import app.crackflix.tv.player.ThumbnailSource
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module

/** The player page. */
val playerModule = module {
	single<PlayerPreferences> { StoredPlayerPreferences(androidContext(), get(), get()) }
	single { PlayerMapper(get(), get(), get(), get(), get()) }
	single<SubtitleSearch> { JellyfinSubtitleSearch(get(), get(), get()) }
	single<ThumbnailSource> { JellyfinThumbnailSource(androidContext(), get(), get()) }
}
