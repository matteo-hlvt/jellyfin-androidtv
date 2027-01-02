package app.crackflix.tv.di

import app.crackflix.tv.calendar.CalendarPreferences
import app.crackflix.tv.calendar.CalendarViewModel
import app.crackflix.tv.calendar.LibraryReleases
import app.crackflix.tv.calendar.ProfileCalendarPreferences
import app.crackflix.tv.calendar.RequestReleases
import org.koin.core.module.dsl.viewModel
import org.koin.dsl.module
import java.time.Clock

val calendarModule = module {
	single { Clock.systemUTC() }
	single<CalendarPreferences> { ProfileCalendarPreferences(get()) }
	viewModel {
		// Both remember what they have read, so every calendar has its own.
		CalendarViewModel(
			library = LibraryReleases(get(), get(), get(), get()),
			requests = RequestReleases(get(), get(), get(), get(), get()),
			preferences = get(),
			text = get(),
			strings = get(),
			loaders = get(),
			clock = get(),
		)
	}
}
