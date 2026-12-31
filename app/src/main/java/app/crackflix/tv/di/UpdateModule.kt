package app.crackflix.tv.di

import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.config.Deployment
import app.crackflix.tv.update.AndroidUpdateInstaller
import app.crackflix.tv.update.InstalledVersion
import app.crackflix.tv.update.UpdateInstaller
import app.crackflix.tv.update.UpdatePreferences
import app.crackflix.tv.update.UpdateRepository
import app.crackflix.tv.update.UpdateServer
import org.jellyfin.androidtv.BuildConfig
import org.koin.android.ext.koin.androidContext
import org.koin.dsl.module
import java.io.File

/** Newer versions of the app itself. */
val updateModule = module {
	single { UpdatePreferences(androidContext()) }
	single<UpdateInstaller> { AndroidUpdateInstaller(androidContext()) }
	single {
		UpdateRepository(
			server = get<Deployment>().updateUrl?.let { UpdateServer(it) },
			folder = File(androidContext().noBackupFilesDir, "updates"),
			installed = InstalledVersion(BuildConfig.VERSION_CODE, BuildConfig.VERSION_NAME, BuildConfig.APPLICATION_ID),
			preferences = get(),
			installer = get(),
			scope = ProcessLifecycleOwner.get().lifecycleScope,
		)
	}
}
