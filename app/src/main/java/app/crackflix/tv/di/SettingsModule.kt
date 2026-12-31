package app.crackflix.tv.di

import androidx.lifecycle.ProcessLifecycleOwner
import androidx.lifecycle.lifecycleScope
import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.settings.AboutSettings
import app.crackflix.tv.settings.AccountSettings
import app.crackflix.tv.settings.AdvancedSettings
import app.crackflix.tv.settings.AppearanceSettings
import app.crackflix.tv.settings.HomeSettings
import app.crackflix.tv.settings.PlaybackSettings
import app.crackflix.tv.settings.RequestSettings
import app.crackflix.tv.settings.ServerSettings
import app.crackflix.tv.settings.SettingsViewModel
import app.crackflix.tv.settings.SubtitleSettings
import app.crackflix.tv.settings.Television
import app.crackflix.tv.settings.UpdateSettings
import org.jellyfin.androidtv.auth.repository.UserRepository
import org.koin.android.ext.koin.androidContext
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module

val settingsModule = module {
	single { Television(androidContext(), get(), get(), get(), get()) }
	single {
		val users = get<UserRepository>()
		ServerSettings(get(), ProcessLifecycleOwner.get().lifecycleScope) { users.currentUser.value?.id }
	}
	viewModel {
		val profiles = get<ProfileRepository>()
		val scope = ProcessLifecycleOwner.get().lifecycleScope
		val account = AccountSettings(get(), get(), get(), get(), get(), get(), get(), get(), get(), get(), scope)
		SettingsViewModel(
			parts = listOf(
				AppearanceSettings(profiles::preferences),
				HomeSettings(get(), get(), get(), get()),
				PlaybackSettings(get(), get(), get(), get()),
				SubtitleSettings(get(), get()),
				RequestSettings(get()),
				account,
				AdvancedSettings(get(), get(), get(), get()),
				UpdateSettings(get(), get(), get(), get()),
				AboutSettings(get()),
			),
			server = get(),
			account = account,
			strings = get(),
			profile = profiles::preferences,
		)
	}
}
