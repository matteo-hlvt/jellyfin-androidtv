package app.crackflix.tv.di

import android.content.Context
import androidx.startup.AppInitializer
import app.crackflix.tv.intro.AppStart
import app.crackflix.tv.intro.Intro
import app.crackflix.tv.intro.IntroVideo
import app.crackflix.tv.intro.PlatformIntroVideo
import org.jellyfin.androidtv.SessionInitializer
import org.koin.android.ext.koin.androidContext
import org.koin.core.parameter.parametersOf
import org.koin.dsl.module

/** The intro, and opening the app with it. */
val introModule = module {
	factory<IntroVideo> { (context: Context) -> PlatformIntroVideo(context) }
	single { Intro { context -> get<IntroVideo> { parametersOf(context) } } }
	single {
		val restoring = AppInitializer.getInstance(androidContext()).initializeComponent(SessionInitializer::class.java)
		AppStart(get(), get(), get(), get(), get(), restoring)
	}
}
