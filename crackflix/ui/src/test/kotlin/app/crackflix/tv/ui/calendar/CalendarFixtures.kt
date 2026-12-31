package app.crackflix.tv.ui.calendar

import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.theme.ChipTone
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** The sample week and month of the design. */
internal object CalendarFixtures {
	val today: LocalDate = LocalDate.of(2026, 8, 10)

	val sources = listOf(
		CalendarSource("shows", "Sonarr", ChipTone.Violet, CrackflixIcons.Tv),
		CalendarSource("movies", "Radarr", ChipTone.Cyan, CrackflixIcons.Film),
	)

	private val nightjar = CalendarItem(
		id = "nightjar-10",
		date = today,
		title = "Nightjar",
		time = LocalTime.of(21, 0),
		subtitle = "S04 E10",
		art = Art(seed = "Nightjar", hue = 238),
		source = "shows",
		status = ReleaseStatus.Downloading,
		progress = .64f,
		remaining = "ETA 6 min",
		facts = listOf("S04 E10", "The Islands", "46m"),
		scores = listOf(MetaChip.Stars("8.4"), MetaChip.Critics("91%"), MetaChip.Tmdb("86%")),
		formats = listOf(MetaChip.Label("2160p HDR10", ChipTone.Cyan), MetaChip.Label("Atmos 7.1", ChipTone.Violet)),
		overview = "A grounded harbour town drifts into open water, and the crew that stayed behind must decide what is worth going back for.",
	)

	val weekItems = listOf(
		nightjar,
		movie(10, "Copper Sky", "Digital · 4K", ReleaseStatus.Downloaded, 16),
		show(11, "The Silent Coast", "S02 E05", 20, 0, 196),
		movie(11, "Harrow & Sons", "Blu-ray · Physical", ReleaseStatus.Downloaded, 60),
		show(12, "Vesper Station", "S04 E10", 21, 0, 268),
		movie(12, "Glasshouse", "Digital · 4K", ReleaseStatus.Scheduled, 96),
		show(13, "Harbourlight", "S03 E02", 20, 30, 28),
		movie(14, "Brand New Day", "Digital · 4K HDR", ReleaseStatus.Scheduled, 6),
		show(14, "The Long Quiet", "S01 E01", 22, 0, 76),
		movie(15, "Salt & Iron", "Digital", ReleaseStatus.Scheduled, 36),
		show(15, "Blackthorn", "S02 E07", 21, 0, 288),
	)

	/** A day of its own with [count] episodes, "episode-1" first. */
	fun episodes(date: LocalDate, count: Int) = List(count) { index ->
		CalendarItem(
			"episode-${index + 1}",
			date,
			"Episode ${index + 1}",
			subtitle = "S01 E%02d".format(index + 1),
			source = "shows",
			status = ReleaseStatus.Scheduled,
		)
	}

	private fun movie(day: Int, title: String, kind: String, status: ReleaseStatus, hue: Int) = CalendarItem(
		idOf(title, day),
		today.withDayOfMonth(day),
		title,
		subtitle = kind,
		art = Art(seed = title, hue = hue),
		source = "movies",
		status = status,
	)

	private fun show(day: Int, title: String, number: String, hour: Int, minute: Int, hue: Int) = CalendarItem(
		idOf(title, day),
		today.withDayOfMonth(day),
		title,
		LocalTime.of(hour, minute),
		number,
		art = Art(seed = title, hue = hue),
		source = "shows",
		status = ReleaseStatus.Scheduled,
	)

	private fun idOf(title: String, day: Int) = "${title.lowercase().replace(Regex("[^a-z]+"), "-")}-$day"

	val monthItems: List<CalendarItem> = CalendarView.Month.days(today, DayOfWeek.MONDAY).flatMapIndexed { index, date ->
		val isOutside = date.month != today.month
		var count = listOf(1, 1, 2, 1, 3, 2, 2)[index % 7]
		if (index % 5 == 2) count--
		if (index % 11 == 0) count++
		if (isOutside) count = count.coerceAtMost(1)
		val picks = if (date == today) listOf(0, 1) else List(count) { (index * 5 + it * 7 + 3) % pool.size }
		picks.map { pick ->
			val (title, note, status) = pool[pick]
			val time = note.takeIf { ':' in it }?.let(LocalTime::parse)
			val item = CalendarItem(
				id = idOf(title, date.dayOfMonth) + if (isOutside) "-${date.monthValue}" else "",
				date = date,
				title = title,
				time = time,
				note = note.takeIf { time == null },
				source = if (time != null) "shows" else "movies",
				status = status,
			)
			if (item.id == nightjar.id) nightjar else item
		}
	}

	private val pool: List<Triple<String, String, ReleaseStatus>>
		get() = listOf(
			Triple("Nightjar", "21:00", ReleaseStatus.Downloading), Triple("Copper Sky", "4K", ReleaseStatus.Downloaded),
			Triple("The Silent Coast", "20:00", ReleaseStatus.Scheduled), Triple("Harrow & Sons", "Blu-ray", ReleaseStatus.Downloaded),
			Triple("Vesper Station", "21:00", ReleaseStatus.Scheduled), Triple("Glasshouse", "4K", ReleaseStatus.Scheduled),
			Triple("Harbourlight", "20:30", ReleaseStatus.Scheduled), Triple("Ashfield Line", "Digital", ReleaseStatus.Scheduled),
			Triple("Brand New Day", "4K HDR", ReleaseStatus.Scheduled), Triple("The Long Quiet", "22:00", ReleaseStatus.Scheduled),
			Triple("Salt & Iron", "Digital", ReleaseStatus.Downloaded), Triple("Blackthorn", "21:00", ReleaseStatus.Scheduled),
			Triple("Kelpie", "20:00", ReleaseStatus.Scheduled), Triple("Marrow Lane", "Digital", ReleaseStatus.Scheduled),
			Triple("Field Notes", "22:30", ReleaseStatus.Scheduled), Triple("Nine Rivers", "Digital", ReleaseStatus.Downloaded),
			Triple("Dead Reckoning", "4K", ReleaseStatus.Scheduled), Triple("Wolf & Whistle", "19:30", ReleaseStatus.Scheduled),
		)

	val week = CalendarState(
		today = today,
		content = CalendarContent.Releases(weekItems),
		sources = sources,
		tonight = nightjar,
		status = "Synced · 4 min ago",
		firstDayOfWeek = DayOfWeek.MONDAY,
	)

	val month = week.copy(view = CalendarView.Month, content = CalendarContent.Releases(monthItems))
}
