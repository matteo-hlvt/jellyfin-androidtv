package app.crackflix.tv.ui.seerr.browse

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.noticeFor
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind

/** A notice in place of the list, with what its button does. */
internal class SeerrNotice(val notice: Notice, private val recovery: Recovery) {
	/** Whether there is nothing to list at all, in which case the button leads to Discover. */
	val offersDiscover: Boolean get() = recovery == Recovery.Discover

	fun run(actions: SeerrActions, listing: BrowseListing) {
		when (recovery) {
			Recovery.Retry -> actions.list.onRetry()
			Recovery.ClearFilters -> listing.filter?.let { actions.list.onFilter(it.cleared()) }
			Recovery.ShowAll -> actions.onRequestFilter(RequestFilter.All)
			Recovery.Discover -> actions.onSelectTab(SeerrTab.Discover)
		}
	}
}

internal enum class Recovery { Retry, ClearFilters, ShowAll, Discover }

/** What to show instead of the list of [tab], or null when there is a list or it is still loading. */
@Composable
internal fun seerrNotice(tab: SeerrTab, listing: BrowseListing, requestFilter: RequestFilter): SeerrNotice? {
	if (listing.content == BrowseContent.Offline) return SeerrNotice(offlineNotice(), Recovery.Retry)
	val isFiltered = (listing.filter?.activeCount ?: 0) > 0
	val shown = noticeFor(listing.content, isFiltered, emptyNotice(tab, requestFilter)) ?: return null
	val recovery = when {
		listing.content is BrowseContent.Failed -> Recovery.Retry
		isFiltered -> Recovery.ClearFilters
		tab != SeerrTab.Requests -> Recovery.Retry
		requestFilter != RequestFilter.All -> Recovery.ShowAll
		else -> Recovery.Discover
	}
	return SeerrNotice(shown, recovery)
}

@Composable
internal fun offlineNotice(): Notice = notice(
	NoticeKind.Offline,
	R.string.crackflix_seerr_browse_offline_title,
	R.string.crackflix_seerr_browse_offline_message,
	R.string.crackflix_seerr_browse_retry,
)

@Composable
private fun emptyNotice(tab: SeerrTab, requestFilter: RequestFilter): Notice = when {
	tab != SeerrTab.Requests -> notice(
		NoticeKind.Empty,
		R.string.crackflix_seerr_browse_empty_title,
		R.string.crackflix_seerr_browse_empty_message,
		R.string.crackflix_seerr_browse_refresh,
	)
	requestFilter != RequestFilter.All -> notice(
		NoticeKind.NoResults,
		requestFilter.empty,
		R.string.crackflix_seerr_browse_filtered_message,
		R.string.crackflix_seerr_browse_show_all,
	)
	else -> notice(
		NoticeKind.Empty,
		requestFilter.empty,
		R.string.crackflix_seerr_browse_no_requests_message,
		R.string.crackflix_seerr_browse_open_discover,
	)
}

@Composable
private fun notice(kind: NoticeKind, @StringRes title: Int, @StringRes message: Int, @StringRes action: Int) =
	Notice(kind, stringResource(title), stringResource(message), stringResource(action))
