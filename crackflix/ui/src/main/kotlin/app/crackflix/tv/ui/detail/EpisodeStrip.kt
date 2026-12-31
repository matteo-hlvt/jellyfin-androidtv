package app.crackflix.tv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.CardMetrics
import app.crackflix.tv.ui.component.CardStrip
import app.crackflix.tv.ui.component.PlayDisc
import app.crackflix.tv.ui.component.ProgressStrip
import app.crackflix.tv.ui.component.RowPlacement
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.WatchedBadge
import app.crackflix.tv.ui.component.icon
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.focusScale
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.model.EpisodeCard
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Picture of an episode in the strip of its season. The labels below it are laid out here, not by the shared card. */
internal val EpisodeArt = CardMetrics(340, 191, 15, 0, 0, 0, CrackflixType.CardTitle, CrackflixType.CardMeta, tag = "16:9")

/** Space between the episodes of a season. */
internal const val EpisodeGap = 24

private const val StripHeight = 278

/** The episodes of a season in one row. */
@Composable
internal fun EpisodeStrip(
	episodes: List<EpisodeCard>,
	next: String?,
	section: FocusGroup,
	actions: SeriesDetailActions,
	modifier: Modifier = Modifier,
) {
	val group = rememberFocusGroup("episodes", remember(episodes) { episodes.map { it.id } }, initialKey = next, owner = null)
	// The strip opens where it will be once the next episode gets focus, so entering it does not scroll.
	val placement = RowPlacement.Detail
	val pitch = EpisodeArt.width + EpisodeGap
	val offset = (episodes.indexOfFirst { it.id == next } * pitch - (placement.pivot ?: 0) + placement.start).coerceAtLeast(0)
	val offsetInCard = with(LocalDensity.current) { (offset % pitch).px.roundToPx() }
	CardStrip(
		count = episodes.size,
		keyOf = { episodes[it].id },
		group = group,
		placement = placement,
		width = EpisodeArt.width,
		height = StripHeight,
		gap = EpisodeGap,
		modifier = modifier.focusItem(section, "episodes", group),
		state = rememberLazyListState(offset / pitch, offsetInCard),
	) { index, origin ->
		val episode = episodes[index]
		EpisodeItem(episode, group, origin, onLongPress = { actions.onEpisodeDetails(episode.id) }) { actions.onEpisode(episode.id) }
	}
}

@Composable
internal fun EpisodePlaceholders(modifier: Modifier = Modifier) {
	val group = rememberFocusGroup("loading", emptyList(), owner = null)
	CardStrip(
		count = 0,
		placeholders = 5,
		keyOf = { "" },
		group = group,
		placement = RowPlacement.Detail,
		width = EpisodeArt.width,
		height = StripHeight,
		gap = EpisodeGap,
		modifier = modifier,
		placeholder = { EpisodePlaceholderCard() },
	) { _, _ -> }
}

@Composable
private fun EpisodeItem(episode: EpisodeCard, group: FocusGroup, origin: TransformOrigin, onLongPress: () -> Unit, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(episode.id)
	val transition = rememberFocusTransition(focused)
	val watched = if (episode.watched) stringResource(R.string.crackflix_state_watched) else null
	val description = listOfNotNull(episode.number, episode.title, episode.detail, watched, episode.overview).joinToString()
	Column(
		Modifier
			.focusScale(transition, origin)
			.width(EpisodeArt.width.px)
			.focusItem(group, episode.id)
			.pressable(onLongPress = onLongPress, onPress = onPress)
			.semantics { contentDescription = description },
	) {
		val shape = RoundedCornerShape(EpisodeArt.radius.px)
		Box(
			Modifier
				.size(EpisodeArt.width.px, EpisodeArt.artHeight.px)
				.focusRing(transition, shape, EpisodeArt.radius.px, FocusGlow.Card)
				.clip(shape),
		) {
			val showsDisc = focused && episode.playable
			Artwork(
				episode.art,
				Modifier.fillMaxSize().alpha(if (episode.unavailable) .45f else 1f),
				title = episode.title.takeUnless { showsDisc },
				titleStyle = rubik(500, 16, 1.3),
				titleAlpha = .78f,
			)
			if (showsDisc) PlayDisc(56, Modifier.align(Alignment.Center))
			if (episode.number != null) EpisodeNumber(episode.number)
			if (episode.watched && CrackflixTheme.appearance.watchedIndicators) {
				WatchedBadge(24, Modifier.align(Alignment.TopEnd).padding(top = 11.px, end = 11.px))
			}
			ProgressStrip(episode.progress, 5.px, Modifier.align(Alignment.BottomStart))
		}
		Row(Modifier.fillMaxWidth().padding(top = 14.px), Arrangement.spacedBy(12.px, Alignment.Start)) {
			val alpha = if (episode.unavailable && !focused) .6f else 1f
			Text(episode.title, rubik(500, 18, 1.25), Modifier.weight(1f).alignByBaseline(), color = colors.ink(alpha))
			if (episode.detail != null) Text(episode.detail, mono(400, 14), Modifier.alignByBaseline(), color = colors.ink(.42f))
		}
		if (episode.overview != null) {
			Text(episode.overview, rubik(400, 15, 1.45), Modifier.padding(top = 7.px), color = colors.ink(.5f), maxLines = 2)
		}
	}
}

/** Labels on artwork stay dark in both themes. */
private val OnArtFill = Color(0xFF06090F).copy(alpha = .72f)

@Composable
private fun EpisodeNumber(number: String) {
	Box(
		Modifier
			.background(OnArtFill, RoundedCornerShape(bottomEnd = 11.px))
			.padding(horizontal = 13.px, vertical = 9.px),
	) {
		Text(number, mono(500, 13, 1, .1), color = Color(0xFFF4F6FB).copy(alpha = .85f))
	}
}

/** Takes the place of the episodes of a season. Unlike a full-page notice it stays between the tabs and the rows below. */
@Composable
internal fun SeasonNotice(notice: Notice, section: FocusGroup, onAction: () -> Unit, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val group = rememberFocusGroup("episodes", listOf("action".takeIf { notice.action != null }), owner = null)
	Row(
		modifier.padding(start = 164.px, end = 96.px).height(StripHeight.px),
		horizontalArrangement = Arrangement.spacedBy(26.px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Box(
			Modifier.size(76.px).background(colors.lift(.06f), CircleShape).border(1.px, colors.lift(.1f), CircleShape),
			contentAlignment = Alignment.Center,
		) {
			Icon(notice.kind.icon, 32.px, tint = colors.ink(.62f), strokeWidth = 1.7f)
		}
		Column(Modifier.widthIn(max = 780.px)) {
			Text(notice.title, rubik(600, 24, 1.2))
			if (notice.message != null) {
				Text(notice.message, rubik(400, 17, 1.5), Modifier.padding(top = 8.px), color = colors.ink(.6f), maxLines = 2)
			}
		}
		if (notice.action != null) {
			Box(Modifier.focusItem(section, "episodes", group).focusGroup(group, FocusLayout.Row).padding(start = 14.px)) {
				SecondaryButton(notice.action, group, "action", size = ButtonSize.Regular, onPress = onAction)
			}
		}
	}
}

@Composable
internal fun emptySeason() = Notice(NoticeKind.Empty, stringResource(R.string.crackflix_detail_season_empty))
