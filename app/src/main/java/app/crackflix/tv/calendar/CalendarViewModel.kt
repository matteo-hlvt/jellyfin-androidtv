package app.crackflix.tv.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.crackflix.tv.library.Failure
import app.crackflix.tv.library.PageLoaderFactory
import app.crackflix.tv.text.MediaText
import app.crackflix.tv.text.Strings
import app.crackflix.tv.ui.calendar.CalendarContent
import app.crackflix.tv.ui.calendar.CalendarFilter
import app.crackflix.tv.ui.calendar.CalendarItem
import app.crackflix.tv.ui.calendar.CalendarState
import app.crackflix.tv.ui.calendar.CalendarView
import app.crackflix.tv.ui.calendar.ReleaseStatus
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

/** What comes out when: the episodes and movies of the library, and what the profile has requested. */
internal class CalendarViewModel(
	library: LibraryReleases,
	private val requests: RequestReleases,
	private val preferences: CalendarPreferences,
	text: MediaText,
	strings: Strings,
	loaders: PageLoaderFactory,
	private val clock: Clock = Clock.systemUTC(),
	private val zone: () -> ZoneId = ZoneId::systemDefault,
) : ViewModel() {
	private val presenter = CalendarPresenter(text, strings)
	private val periods = Periods(library, requests, clock, ::publish)
	private val details = KnownDetails(viewModelScope, library, ::releaseOf, ::publish)
	private val loader = loaders.create(viewModelScope) {
		periods.expire()
		details.expire()
		load(after = Duration.ZERO).join()
	}

	/** Whose calendar this is, if there is a request server to tell. */
	private var login: Long? = null
	private var isVisible = false
	private var today = now().toLocalDate()
	private var view = preferences.view
	private var date = today
	private var filter = preferences.filter
	private var failure: Failure? = null

	/** Whether the filter offers states that only requests can have. Once it does, it goes on. */
	private var offersRequests = false
	private var loading: Job? = null
	private var ticking: Job? = null

	private val firstDayOfWeek get() = WeekFields.of(Locale.getDefault()).firstDayOfWeek

	/** The days on screen. */
	private val days get() = view.days(date, firstDayOfWeek).let { Days(it.first(), it.last()) }

	private val focusedItem: CalendarItem?
		get() = details.focused?.let(::releaseOf)?.let { presenter.item(it, now(), details[it.id]) }

	private val _state =
		MutableStateFlow(CalendarState(today, view, sources = presenter.sources, filter = filter, firstDayOfWeek = firstDayOfWeek))
	val state: StateFlow<CalendarState> = _state.asStateFlow()

	init {
		requests.logins.filterNotNull().onEach(::onLogin).launchIn(viewModelScope)
		requests.changes.onEach { refresh() }.launchIn(viewModelScope)
	}

	fun onShow() {
		isVisible = true
		// Somebody who left the calendar on today wants to find it there on the next day too.
		val wasOnToday = date == today
		today = now().toLocalDate()
		if (wasOnToday && date != today) show(view, today) else publish()
		loader.onShow()
		ticking?.cancel()
		ticking = viewModelScope.launch {
			while (true) {
				delay((MillisPerMinute - clock.millis() % MillisPerMinute).milliseconds)
				onMinute()
			}
		}
	}

	fun onHide() {
		isVisible = false
		ticking?.cancel()
		loader.onHide()
	}

	/** Shows the week or month around [date]. What was seen before is there at once. */
	fun show(view: CalendarView, date: LocalDate) {
		if (view != this.view) preferences.view = view
		this.view = view
		this.date = date
		failure = null
		publish()
		// Nobody reads the weeks that fly by.
		if (periods.isFresh(days)) loading?.cancel() else load(after = Dwell)
	}

	fun onFilter(filter: CalendarFilter) {
		this.filter = filter
		preferences.filter = filter
		publish()
	}

	/** Loads what the calendar does not know about the release [id] yet, once focus rests on it. */
	fun onFocus(id: String) {
		if (id == details.focused) return
		details.onFocus(id)
		_state.update { it.copy(details = focusedItem) }
	}

	/** @return false when trying again is of no use, because the server no longer accepts the profile. */
	fun retry(): Boolean {
		if (failure == Failure.SignedOut) return false
		failure = null
		periods.forget(days)
		requests.retry()
		publish()
		loader.reload()
		return true
	}

	/** The release behind an item of the calendar. */
	fun releaseOf(id: String): Release? = listOfNotNull(periods.find(days), periods.find(Days(today, today)))
		.firstNotNullOfOrNull { period -> period.releases.find { it.id == id } }

	private fun now(): LocalDateTime = LocalDateTime.ofInstant(clock.instant(), zone())

	private fun load(after: Duration): Job {
		loading?.cancel()
		return viewModelScope.launch {
			delay(after)
			failure = periods.load(days)
			if (failure != null || periods.find(days)?.gap != null) loader.invalidate()
			publish()
			// What is announced for today stays in sight while other weeks are.
			val day = Days(today, today)
			if (failure == null && !periods.isFresh(day)) periods.load(day)
		}.also { loading = it }
	}

	/** Loads again as soon as somebody looks. */
	private fun refresh() = if (isVisible) loader.reload() else loader.invalidate()

	private fun onMinute() {
		val isNewDay = today != now().toLocalDate()
		today = now().toLocalDate()
		publish()
		if (isNewDay) return loader.reload()
		if (loading?.isActive == true || failure == Failure.SignedOut) return
		// What is out of date or could not be loaded gets there without anybody having to ask.
		if (!periods.isFresh(days)) return loader.reload()
		val isDownloading = periods.find(days)?.releases.orEmpty().any { it.download != null && !it.isHere && it.date in days }
		if (isDownloading) loading = viewModelScope.launch { if (!periods.updateDownloads(days)) loader.reload() }
	}

	/** Nothing of the last profile may be left, neither what it requested nor what its library had. */
	private fun onLogin(login: Long) {
		val last = this.login
		this.login = login
		if (last == null || last == login) return
		loading?.cancel()
		periods.clear()
		details.clear()
		failure = null
		offersRequests = false
		view = preferences.view
		filter = preferences.filter
		date = today
		publish()
		refresh()
	}

	private fun publish() {
		val days = days
		val now = now()
		val period = periods.find(days)
		val failure = failure
		val announced = periods.find(Days(today, today))?.releases.orEmpty()
			.filter { filter.shows(presenter.item(it, now)) }
			.announcedAt(now)
		_state.value = CalendarState(
			today = today,
			view = view,
			date = date,
			content = when {
				period != null -> CalendarContent.Releases(
					items = period.releases.filter { it.date in days }.map { presenter.item(it, now) },
					next = periods.nextAfter(days),
				)

				failure != null -> presenter.failure(failure)
				else -> CalendarContent.Loading
			},
			sources = presenter.sources,
			tonight = announced?.let { presenter.item(it, now, details[it.id]) },
			details = focusedItem,
			status = period?.let { presenter.status(it.gap, it.loadedAt, clock.instant()) },
			isIncomplete = period?.gap != null,
			filter = filter.copy(statuses = offeredStatuses()),
			firstDayOfWeek = firstDayOfWeek,
		)
		if (announced != null) details.onAnnounce(announced.id)
	}

	private fun offeredStatuses(): List<ReleaseStatus> {
		offersRequests = offersRequests || requests.isConnected || filter.hiddenStatuses.any { it in OnlyRequested }
		return ReleaseStatus.entries.filter { offersRequests || it !in OnlyRequested }
	}

	private companion object {
		val Dwell = 300.milliseconds
		const val MillisPerMinute = 60_000L
		val OnlyRequested = setOf(ReleaseStatus.Requested, ReleaseStatus.Downloading, ReleaseStatus.Downloaded)
	}
}
