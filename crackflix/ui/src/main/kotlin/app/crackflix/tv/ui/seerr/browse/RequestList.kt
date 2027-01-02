package app.crackflix.tv.ui.seerr.browse

import android.content.res.Resources
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.browse.BrowseContent
import app.crackflix.tv.ui.browse.BrowseListing
import app.crackflix.tv.ui.browse.reflectionOf
import app.crackflix.tv.ui.component.HeaderState
import app.crackflix.tv.ui.component.Option
import app.crackflix.tv.ui.component.OptionSheet
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.ToolbarItem
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Id of the toolbar control and the sheet it opens. */
internal const val RequestFilterSheet = "status"

@Composable
internal fun requestFilterItem(filter: RequestFilter): ToolbarItem {
	val label = stringResource(filter.label)
	val description = stringResource(R.string.crackflix_seerr_browse_filter_description, label)
	return ToolbarItem(RequestFilterSheet, CrackflixIcons.SlidersHorizontal, label, description)
}

/** Choosing a filter applies it and closes the sheet. */
@Composable
internal fun RequestFilterSheet(filter: RequestFilter, onSelect: (RequestFilter) -> Unit, onDismiss: () -> Unit) {
	OptionSheet(
		title = stringResource(R.string.crackflix_seerr_browse_filter_title),
		options = RequestFilter.entries.map { Option(it.name, stringResource(it.label), icon = it.icon) },
		selected = setOf(filter.name),
		onSelect = { id ->
			onDismiss()
			if (id != filter.name) onSelect(RequestFilter.valueOf(id))
		},
		onDismiss = onDismiss,
	)
}

@Composable
internal fun requestLegend(filter: RequestFilter): String {
	val requests = stringResource(R.string.crackflix_seerr_browse_my_requests)
	return if (filter == RequestFilter.All) requests else "$requests · ${stringResource(filter.label)}"
}

/** The Requests tab as a list whose cards and pill say when and for which seasons each title was requested. */
@Composable
internal fun rememberRequestListing(state: SeerrState): BrowseListing {
	val resources = LocalResources.current
	val listing = state.listing
	return remember(listing, state.requestDetails, resources) {
		fun MediaCard.described(): MediaCard {
			val detail = state.requestDetails[id] ?: RequestDetail()
			val facts = listOfNotNull(
				detail.requestedOn?.let { resources.getString(R.string.crackflix_seerr_browse_requested_on, it) },
				seasonLabel(detail.seasons, resources, isShort = false),
			)
			val reflection = listing.reflectionOf(this)
			return copy(
				meta = listOfNotNull(detail.requestedOn, seasonLabel(detail.seasons, resources, isShort = true))
					.joinToString(" · ")
					.ifEmpty { meta },
				reflection = reflection.copy(facts = reflection.facts + facts),
			)
		}

		val content = listing.content
		if (content !is BrowseContent.Items) listing
		// The details of the focused card are part of its reflection now.
		else listing.copy(
			content = content.copy(library = content.library.copy(items = content.library.items.map { it?.described() })),
			details = null,
		)
	}
}

/** "Seasons 1–3, 5, Specials" or, where there is little room, "S1–3, 5, SP". Null without any season. */
private fun seasonLabel(seasons: List<Int>, resources: Resources, isShort: Boolean): String? {
	val numbers = seasons.filter { it > 0 }.distinct().sorted()
	val numbered = when {
		numbers.isEmpty() -> null
		isShort -> resources.getString(R.string.crackflix_seerr_browse_seasons_short, ranges(numbers))
		else -> resources.getQuantityString(R.plurals.crackflix_seerr_browse_seasons, numbers.size, ranges(numbers))
	}
	val specials = if (0 !in seasons) null
	else resources.getString(if (isShort) R.string.crackflix_seerr_browse_specials_short else R.string.crackflix_seerr_browse_specials)
	return listOfNotNull(numbered, specials).joinToString(", ").ifEmpty { null }
}

/** Joins sorted numbers, with runs shortened: 1, 2, 3, 5 becomes "1–3, 5". */
private fun ranges(numbers: List<Int>): String {
	val runs = mutableListOf<IntRange>()
	numbers.forEach { number ->
		val run = runs.lastOrNull()
		if (run != null && run.last == number - 1) runs[runs.lastIndex] = run.first..number else runs += number..number
	}
	return runs.joinToString { if (it.first == it.last) "${it.first}" else "${it.first}–${it.last}" }
}

/** What is left of the limits, beside the tabs. A used-up limit is tinted. Folds away with the [header]. */
@Composable
internal fun QuotaLines(quotas: List<RequestQuota>, header: HeaderState) {
	val colors = CrackflixTheme.colors
	Column(
		Modifier
			.graphicsLayer {
				alpha = 1f - header.fraction()
				translationY = -header.fraction() * 120.px.toPx()
			}
			.padding(start = 872.px, top = 124.px)
			.height(58.px)
			.widthIn(max = 480.px),
		verticalArrangement = Arrangement.spacedBy(8.px, Alignment.CenterVertically),
	) {
		quotas.forEach { quota ->
			val color = if (quota.remaining > 0) colors.ink(.6f) else colors.chip(ChipTone.Amber).text
			Text(quotaText(quota), rubik(400, 16), color = color)
		}
	}
}

@Composable
private fun quotaText(quota: RequestQuota): String {
	val period = when (quota.days) {
		null -> ""
		1 -> stringResource(R.string.crackflix_seerr_browse_quota_day)
		7 -> stringResource(R.string.crackflix_seerr_browse_quota_week)
		else -> pluralStringResource(R.plurals.crackflix_seerr_browse_quota_days, quota.days, quota.days)
	}
	val noun = if (quota.type == MediaType.Movie) R.plurals.crackflix_seerr_browse_quota_movies
	else R.plurals.crackflix_seerr_browse_quota_seasons
	return pluralStringResource(noun, quota.limit, quota.remaining.coerceAtLeast(0), quota.limit, period).trimEnd()
}
