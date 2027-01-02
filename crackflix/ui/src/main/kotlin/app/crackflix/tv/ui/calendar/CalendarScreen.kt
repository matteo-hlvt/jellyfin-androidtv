package app.crackflix.tv.ui.calendar

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Ambient
import app.crackflix.tv.ui.component.BrowsePage
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.PageTitle
import app.crackflix.tv.ui.component.Tab
import app.crackflix.tv.ui.component.ToolbarItem
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.px
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.flow.first

/** What is released when: a week in columns of posters, or a month at a glance. */
@Composable
fun CalendarScreen(state: CalendarState, actions: CalendarActions, modifier: Modifier = Modifier) {
	val dates = rememberCalendarDates()
	val focus = rememberScreenFocus("content")
	// Where focus is on the page. Another week or month opens at the same weekday or day of the month.
	var day by rememberSaveable(state.date) { mutableStateOf(state.date) }
	var position by rememberSaveable { mutableIntStateOf(0) }
	var focused by remember { mutableStateOf<CalendarItem?>(null) }
	var isFilterOpen by rememberSaveable { mutableStateOf(false) }
	var openDay by rememberSaveable { mutableStateOf<LocalDate?>(null) }
	// Counts the presses on "Jump to today", each of which starts the page anew.
	var visits by rememberSaveable { mutableIntStateOf(0) }
	var isJumping by remember { mutableStateOf(false) }

	val handler = remember(dates, state.sources, actions) {
		ReleaseHandler(
			dates = dates,
			sources = state.sources,
			onFocus = { item, index ->
				day = item.date
				position = index
				focused = item
				actions.onFocus(item)
			},
			onOpen = actions.onOpen,
			onShowDay = { openDay = it },
		)
	}
	val loaded = state.content as? CalendarContent.Releases
	val items = remember(loaded, state.filter) { loaded?.items?.filter(state.filter::shows)?.groupBy { it.date } }
	val days = remember(state.view, state.date, state.firstDayOfWeek) { state.view.days(state.date, state.firstDayOfWeek) }
	val tonight = state.tonight?.takeIf(state.filter::shows)
	val notice = noticeFor(state, items.isNullOrEmpty(), dates)

	LaunchedEffect(state.date, visits, items, notice) {
		if (isJumping && state.date == state.today && (items != null || notice != null)) {
			isJumping = false
			if (focus.isActive("toolbar")) focus.focus("content")
		}
	}
	LaunchedEffect(items) {
		if (items == null) return@LaunchedEffect
		// A week that is over has nothing to land on. The first visit takes focus after this effect starts.
		snapshotFlow { focus.isOwner }.first { it }
		if (!focus.hasActiveItem && !focus.focus("content")) focus.focus("toolbar")
	}

	Box(modifier.fillMaxSize()) {
		BrowsePage(
			title = title(state),
			ambient = if (state.view == CalendarView.Week) Ambient.Calendar else Ambient.CalendarMonth,
			ambientArt = { focused?.art },
			focus = focus,
			tabs = listOf(
				Tab(CalendarView.Week.name, stringResource(R.string.crackflix_calendar_week)),
				Tab(CalendarView.Month.name, stringResource(R.string.crackflix_calendar_month)),
			),
			selectedTab = state.view.name,
			toolbar = toolbar(state, days, dates),
			hasPill = false,
			onSelectTab = { id -> if (id != state.view.name) actions.onShow(CalendarView.valueOf(id), day) },
			onToolbar = { id ->
				when (id) {
					Previous -> actions.onShow(state.view, state.paged(day, -1))
					Next -> actions.onShow(state.view, state.paged(day, 1))
					Filters -> isFilterOpen = true
					Today -> {
						day = state.today
						position = 0
						visits++
						isJumping = true
						actions.onShow(state.view, state.today)
					}
				}
			},
		) { page ->
			// Looks the release up again: after a refresh it may have changed, and it is not part of another week.
			val details = {
				focused?.let { last -> items?.get(last.date)?.firstOrNull { it.id == last.id } }
					?.let { item -> state.details?.takeIf { it.id == item.id } ?: item }
			}
			key(state.date, visits) {
				val place = CalendarPlace(day, position)
				when {
					notice != null -> NoticePanel(notice, Modifier.padding(start = 100.px, top = 100.px), onExit = page::leave) {
						when {
							notice.kind == NoticeKind.NoResults -> actions.onFilter(state.filter.cleared())
							loaded?.next != null -> actions.onShow(state.view, loaded.next)
							else -> actions.onRetry()
						}
					}
					state.view == CalendarView.Week -> {
						val week = remember(days, state.today, items) { WeekDays(days, state.today, items) }
						WeekView(week, tonight, details, place, handler, page::leave)
					}
					else -> {
						val month = remember(days, state.today, items) { MonthDays(days, YearMonth.from(state.date), state.today, items) }
						MonthView(month, details, place, handler, page::leave)
					}
				}
			}
		}
		val isMonth = state.view == CalendarView.Month
		val counted = items?.filterKeys { !isMonth || YearMonth.from(it) == YearMonth.from(state.date) }?.values?.flatten()
		CalendarLegend(state.sources, counted, if (isMonth) dates.month(state.date) else null, dates)
	}

	if (isFilterOpen) FilterSheet(state.filter, state.sources, actions.onFilter) { isFilterOpen = false }
	val listed = openDay?.let { items?.get(it) }
	if (listed != null) DaySheet(listed.first().date, listed, handler) { openDay = null }
}

private const val Previous = "previous"
private const val Next = "next"
private const val Filters = "filters"
private const val Today = "today"

/** The day [steps] weeks or months from [day]. A month also shows days of its neighbours, which do not count as a step. */
private fun CalendarState.paged(day: LocalDate, steps: Long): LocalDate = when (view) {
	CalendarView.Week -> day.plusWeeks(steps)
	CalendarView.Month -> (if (YearMonth.from(day) == YearMonth.from(date)) day else date).plusMonths(steps)
}

@Composable
private fun title(state: CalendarState): PageTitle {
	val failed = state.sources.filter { it.isUnavailable }
	val hasContent = state.content is CalendarContent.Loading || state.content is CalendarContent.Releases
	return PageTitle(
		text = stringResource(R.string.crackflix_calendar_title),
		detail = state.sources.joinToString(" + ") { it.label }.ifEmpty { null },
		status = when {
			// The notice on the page says what is wrong.
			!hasContent -> null
			failed.isEmpty() -> state.status
			else -> stringResource(R.string.crackflix_calendar_source_unavailable, failed.joinToString(" + ") { it.label })
		},
		statusTone = if (failed.isEmpty() && !state.isIncomplete) ChipTone.Green else ChipTone.Amber,
	)
}

@Composable
private fun toolbar(state: CalendarState, days: List<LocalDate>, dates: CalendarDates): List<ToolbarItem> {
	val isWeek = state.view == CalendarView.Week
	val period = if (isWeek) {
		val range = dates.range(days.first(), days.last(), state.today)
		stringResource(R.string.crackflix_calendar_week_label, days.first().weekNumber(), range)
	} else dates.monthAndYear(state.date)
	val previous = if (isWeek) R.string.crackflix_calendar_previous_week else R.string.crackflix_calendar_previous_month
	val next = if (isWeek) R.string.crackflix_calendar_next_week else R.string.crackflix_calendar_next_month
	return listOfNotNull(
		ToolbarItem(Previous, CrackflixIcons.ChevronLeft, description = stringResource(previous)),
		ToolbarItem("period", null, dates.upper(period)),
		ToolbarItem(Next, CrackflixIcons.ChevronRight, description = stringResource(next)),
		ToolbarItem(
			Filters,
			CrackflixIcons.SlidersHorizontal,
			stringResource(R.string.crackflix_calendar_filters),
			count = state.filter.activeCount.takeIf { it > 0 },
			startsGroup = true,
		).takeIf { state.sources.isNotEmpty() || state.filter.statuses.isNotEmpty() },
		ToolbarItem(Today, CrackflixIcons.CalendarDays, stringResource(R.string.crackflix_calendar_jump_to_today)),
	)
}

/** What takes the place of the days, if there is nothing to show in them. */
@Composable
private fun noticeFor(state: CalendarState, isEmpty: Boolean, dates: CalendarDates): Notice? {
	val retry = stringResource(R.string.crackflix_calendar_retry)
	return when (val content = state.content) {
		CalendarContent.Loading -> null
		CalendarContent.Offline -> Notice(
			NoticeKind.Offline,
			stringResource(R.string.crackflix_calendar_offline_title),
			stringResource(R.string.crackflix_calendar_offline_message),
			retry,
		)
		is CalendarContent.Failed -> Notice(
			NoticeKind.Error,
			stringResource(R.string.crackflix_calendar_error_title),
			content.message ?: stringResource(R.string.crackflix_calendar_error_message),
			content.action ?: retry,
		)
		is CalendarContent.Releases -> when {
			!isEmpty -> null
			content.items.isNotEmpty() -> Notice(
				NoticeKind.NoResults,
				stringResource(R.string.crackflix_calendar_filtered_title),
				stringResource(R.string.crackflix_calendar_filtered_message),
				stringResource(R.string.crackflix_calendar_show_all),
			)
			else -> Notice(
				NoticeKind.Empty,
				stringResource(R.string.crackflix_calendar_nothing_scheduled),
				stringResource(
					if (state.view == CalendarView.Week) R.string.crackflix_calendar_empty_week_message
					else R.string.crackflix_calendar_empty_month_message,
				),
				if (content.next != null) stringResource(R.string.crackflix_calendar_go_to_next, dates.short(content.next)) else retry,
			)
		}
	}
}
