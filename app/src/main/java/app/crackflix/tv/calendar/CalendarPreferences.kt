package app.crackflix.tv.calendar

import app.crackflix.tv.profile.ProfileRepository
import app.crackflix.tv.ui.calendar.CalendarFilter
import app.crackflix.tv.ui.calendar.CalendarView
import app.crackflix.tv.ui.calendar.ReleaseStatus

/** How the profile that is signed in likes its calendar. */
interface CalendarPreferences {
	var view: CalendarView

	/** What the profile hides. The states it can pick from are up to the page. */
	var filter: CalendarFilter
}

class ProfileCalendarPreferences(private val profiles: ProfileRepository) : CalendarPreferences {
	override var view: CalendarView
		get() = profiles.preferences?.calendarView ?: CalendarView.Week
		set(value) {
			profiles.preferences?.calendarView = value
		}

	override var filter: CalendarFilter
		get() {
			val hidden = profiles.preferences?.hiddenOnCalendar.orEmpty()
			val statuses = ReleaseStatus.entries.filter { it.name in hidden }
			return CalendarFilter(hiddenSources = hidden - statuses.map { it.name }.toSet(), hiddenStatuses = statuses.toSet())
		}
		set(value) {
			profiles.preferences?.hiddenOnCalendar = value.hiddenSources + value.hiddenStatuses.map { it.name }
		}
}
