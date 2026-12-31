package app.crackflix.tv.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.TintedChip
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px

/** Technical details of the running playback. It stays on screen when the controls hide and never takes focus. */
@Composable
internal fun StatsPanel(stats: PlayerStats, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(16.px)
	Column(
		modifier
			.width(750.px)
			.background(colors.railNotch.copy(alpha = .84f), shape)
			.border(1.px, colors.lift(.1f), shape)
			.padding(start = 25.px, top = 21.px, end = 25.px, bottom = 23.px),
	) {
		Row(
			Modifier.fillMaxWidth().padding(bottom = 16.px),
			horizontalArrangement = Arrangement.SpaceBetween,
			verticalAlignment = Alignment.CenterVertically,
		) {
			Kicker(stringResource(R.string.crackflix_player_stats_title), size = 10.5)
			TintedChip(
				stringResource(R.string.crackflix_player_stats_live).uppercase(),
				ChipTone.Violet,
				height = 26,
				style = mono(500, 11, 1, .1),
			)
		}
		Column(verticalArrangement = Arrangement.spacedBy(4.px)) {
			stats.facts.chunked(2).forEach { pair ->
				Row(horizontalArrangement = Arrangement.spacedBy(30.px)) {
					pair.forEach { StatsFact(it, Modifier.weight(1f)) }
					if (pair.size == 1) Box(Modifier.weight(1f))
				}
			}
		}
		if (stats.tracks.isNotEmpty()) {
			Box(Modifier.fillMaxWidth().padding(top = 18.px, bottom = 16.px).height(1.px).background(colors.lift(.09f)))
			Kicker(stringResource(R.string.crackflix_player_stats_tracks), Modifier.padding(bottom = 12.px), size = 10.5)
			TrackTable(stats.tracks)
		}
	}
}

/** A label with its value. A long value is shown in full, and the label wraps beside it. */
@Composable
private fun StatsFact(fact: Fact, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val style = mono(400, 15, 1.7)
	Row(modifier, Arrangement.spacedBy(14.px)) {
		Text(fact.label, style, Modifier.weight(1f), color = colors.ink(.5f), maxLines = 2)
		Text(fact.value, style, Modifier.widthIn(max = 250.px), color = colors.ink(.85f), maxLines = 2)
	}
}

@Composable
private fun TrackTable(tracks: List<TrackStats>) {
	val colors = CrackflixTheme.colors
	val header = mono(500, 12, 1, .1)
	Row(Modifier.fillMaxWidth().padding(start = 30.px, end = 8.px, bottom = 8.px)) {
		Text(stringResource(R.string.crackflix_player_stats_type).uppercase(), header, Modifier.width(62.px), color = colors.ink(.4f))
		Text(stringResource(R.string.crackflix_player_stats_codec).uppercase(), header, Modifier.weight(1f), color = colors.ink(.4f))
		Text(stringResource(R.string.crackflix_player_stats_labels).uppercase(), header, color = colors.ink(.4f))
	}
	tracks.forEach { track ->
		val tint = colors.chipViolet
		val style = mono(400, 14)
		val text = if (track.selected) colors.ink() else colors.ink(.55f)
		Row(
			Modifier
				.fillMaxWidth()
				.height(34.px)
				.then(if (track.selected) Modifier.background(tint.fill, RoundedCornerShape(7.px)) else Modifier)
				.padding(horizontal = 8.px),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Box(Modifier.width(22.px)) {
				if (track.selected) {
					val selected = stringResource(R.string.crackflix_state_selected)
					Icon(CrackflixIcons.Check, 15.px, tint = tint.text, strokeWidth = 2.6f, contentDescription = selected)
				}
			}
			Text(track.type, style, Modifier.width(62.px), color = text)
			Text(track.codec, style, Modifier.weight(1f).padding(end = 16.px), color = text)
			if (track.labels != null) Text(track.labels, style, color = colors.ink(.5f))
		}
	}
}
