package app.crackflix.tv.ui.calendar

import androidx.compose.runtime.Immutable
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MetaChip
import app.crackflix.tv.ui.theme.ChipTone
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.temporal.WeekFields
import java.util.Locale

/** Everything the calendar shows. All dates and times are in the time zone of the television. */
@Immutable
data class CalendarState(
	val today: LocalDate,
	val view: CalendarView = CalendarView.Week,
	/** The week or month around this day is shown, and focus starts on it. */
	val date: LocalDate = today,
	val content: CalendarContent = CalendarContent.Loading,
	/** Where releases come from, in the order of the legend. */
	val sources: List<CalendarSource> = emptyList(),
	/** What the banner above the week announces, normally the next release of today. It stays while other weeks are shown. */
	val tonight: CalendarItem? = null,
	/** Complete details of the focused release, once they have loaded. Until then the pill shows what the release itself carries. */
	val details: CalendarItem? = null,
	/** Age of the data, shown beside the page title: "Synced · 4 min ago". */
	val status: String? = null,
	/** Set when something is missing on the page and [status] says so. */
	val isIncomplete: Boolean = false,
	val filter: CalendarFilter = CalendarFilter(),
	val firstDayOfWeek: DayOfWeek = WeekFields.of(Locale.getDefault()).firstDayOfWeek,
)

enum class CalendarView {
	Week,
	Month,
	;

	/**
	 * The days this view shows for the week or month around [date]: seven, or the six weeks that hold the whole month. This is the
	 * range the app has to load.
	 */
	fun days(date: LocalDate, firstDayOfWeek: DayOfWeek): List<LocalDate> {
		val anchor = if (this == Month) date.withDayOfMonth(1) else date
		val start = anchor.minusDays(((anchor.dayOfWeek.value - firstDayOfWeek.value + 7) % 7).toLong())
		return List(if (this == Month) 42 else 7) { start.plusDays(it.toLong()) }
	}
}

/** The releases of the week or month on screen, or why there are none. */
sealed interface CalendarContent {
	data object Loading : CalendarContent

	/**
	 * @param items every release of [CalendarView.days], in the order they are shown within a day.
	 * @param next the day of the first release after this week or month. An empty page offers to go there.
	 */
	data class Releases(val items: List<CalendarItem>, val next: LocalDate? = null) : CalendarContent

	data object Offline : CalendarContent

	/**
	 * @param message what went wrong, when there is more to say than that it did.
	 * @param action what the button does, if not trying again.
	 */
	data class Failed(val message: String? = null, val action: String? = null) : CalendarContent
}

/** One release on one day. */
@Immutable
data class CalendarItem(
	/** Stable and unique within the calendar. A title that is released twice needs an id for each release. */
	val id: String,
	val date: LocalDate,
	val title: String,
	val time: LocalTime? = null,
	/** Episode number or kind of release: "S04 E10", "Digital · 4K". */
	val subtitle: String? = null,
	/** Takes the place of the time in the month view for releases without one: "4K", "Blu-ray". */
	val note: String? = null,
	val art: Art = Art(seed = title),
	/** Id of the [CalendarSource] it comes from. */
	val source: String? = null,
	val status: ReleaseStatus? = null,
	/** Downloaded fraction, 0 to 1. */
	val progress: Float? = null,
	/** Time left while downloading: "ETA 6 min". */
	val remaining: String? = null,
	/** Shown beside the title in the pill, such as episode number, episode title and length. Defaults to [subtitle]. */
	val facts: List<String> = listOfNotNull(subtitle),
	/** Scores, which the pill shows before the download state. */
	val scores: List<MetaChip> = emptyList(),
	/** Resolution and audio, which the pill shows after the download state. */
	val formats: List<MetaChip> = emptyList(),
	val overview: String? = null,
)

enum class ReleaseStatus { Scheduled, Requested, Downloading, Downloaded, Available, Missing }

/** A service that announces releases. */
@Immutable
data class CalendarSource(
	val id: String,
	val label: String,
	/** Colour of its dot and badge: violet for shows, cyan for movies. */
	val tone: ChipTone,
	val icon: CrackflixIcon? = null,
	/** Set when this source failed while others work. The page says so beside its title and leaves the source out of the counts. */
	val isUnavailable: Boolean = false,
)

/** What the calendar leaves out. The page applies it to the releases it is given, the app only keeps it. */
@Immutable
data class CalendarFilter(
	val hiddenSources: Set<String> = emptySet(),
	val hiddenStatuses: Set<ReleaseStatus> = emptySet(),
	/** Download states the filter sheet offers. */
	val statuses: List<ReleaseStatus> = ReleaseStatus.entries,
) {
	val activeCount: Int get() = hiddenSources.size + hiddenStatuses.size

	fun shows(item: CalendarItem): Boolean = item.source !in hiddenSources && item.status !in hiddenStatuses

	fun cleared(): CalendarFilter = copy(hiddenSources = emptySet(), hiddenStatuses = emptySet())
}

/** What the user can do on the calendar. */
@Immutable
class CalendarActions(
	/** Shows the week or month around a day. The page keeps its place while the new releases load. */
	val onShow: (CalendarView, LocalDate) -> Unit = { _, _ -> },
	/** Select on a release: opens its details. */
	val onOpen: (CalendarItem) -> Unit = {},
	/** Focus moved to a release. Use it to load [CalendarState.details]. */
	val onFocus: (CalendarItem) -> Unit = {},
	val onFilter: (CalendarFilter) -> Unit = {},
	/** Loads the calendar again after it failed or while offline. */
	val onRetry: () -> Unit = {},
)
