package app.crackflix.tv.ui.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.focus.CircleRadius
import app.crackflix.tv.ui.focus.FocusGlow
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusTransition
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.focusScale
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.image.ArtTint
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.image.artworkTint
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaType
import app.crackflix.tv.ui.model.RequestStatus
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.theme.ChipTone
import app.crackflix.tv.ui.theme.CrackflixPalette
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.JetBrainsMono
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Geometry of one card type, in design pixels. */
@Immutable
class CardMetrics internal constructor(
	val width: Int,
	val artHeight: Int,
	val radius: Int,
	/** Height of the title and meta block, including the gap to the artwork. */
	val labelHeight: Int,
	val titleGap: Int,
	val metaGap: Int,
	val titleStyle: TextStyle,
	val metaStyle: TextStyle,
	val progressHeight: Int = 5,
	val tag: String,
	val tint: ArtTint = ArtTint.Row,
	/** Diameter of circular artwork that is narrower than its cell. */
	val circle: Int? = null,
) {
	val height: Int get() = artHeight + labelHeight
}

/** Width of eight posters and the gaps between them. */
private const val GridWidth = 1722

/** The card types of the design. */
object Cards {
	val Poster = CardMetrics(196, 294, 13, 48, 11, 4, CrackflixType.PosterTitle, CrackflixType.PosterMeta, tag = "2:3")
	val Landscape = CardMetrics(352, 198, 15, 58, 14, 6, CrackflixType.CardTitle, CrackflixType.CardMeta, progressHeight = 6, tag = "16:9")
	val Episode = CardMetrics(372, 209, 15, 55, 13, 6, rubik(500, 18, 1.25), CrackflixType.CardMeta, tag = "16:9")

	/** Cast and crew: a 132 px circle inside its hairline. */
	val Cast = CardMetrics(
		134, 134, 67, 55, 12, 4, rubik(500, 16, 1.3), rubik(400, 14, 1.3), tag = "1:1", tint = ArtTint.Cast, circle = 134,
	)

	/** People grid: a 174 px circle with its hairline, centred in a poster-wide cell. */
	val Person = CardMetrics(
		196, 174, 87, 54, 12, 4, rubik(500, 16, 1.25), rubik(400, 14, 1.3), tag = "1:1", tint = ArtTint.Cast, circle = 174,
	)

	/** Posters sized so [columns] of them fill the width of a page. */
	fun posters(columns: Int): CardMetrics {
		if (columns == 8) return Poster
		val width = (GridWidth - (columns - 1) * 22) / columns
		return CardMetrics(
			width, width * 3 / 2, 13, Poster.labelHeight, Poster.titleGap, Poster.metaGap, Poster.titleStyle, Poster.metaStyle, tag = "2:3",
		)
	}

	fun of(style: RowStyle): CardMetrics = when (style) {
		RowStyle.Poster -> Poster
		RowStyle.Landscape -> Landscape
		RowStyle.Episode -> Episode
		RowStyle.Cast -> Cast
	}
}

/**
 * A focusable card: artwork with badges, a title and a meta line. The whole card scales while focused.
 *
 * @param origin where the card grows from. Rows pass a start or end origin for their first and last card so the content margin
 * stays straight.
 */
@Composable
fun MediaCardItem(
	card: MediaCard,
	metrics: CardMetrics,
	group: FocusGroup,
	modifier: Modifier = Modifier,
	origin: TransformOrigin = TransformOrigin.Center,
	onLongPress: (() -> Unit)? = null,
	onPress: () -> Unit,
) {
	val focused by group.isFocused(card.id)
	val transition = rememberFocusTransition(focused)
	val isCircle = metrics.circle != null
	val description = cardDescription(card)

	Column(
		modifier = modifier
			.focusScale(transition, origin)
			.width(metrics.width.px)
			.focusItem(group, card.id)
			.pressable(onPress = onPress, onLongPress = onLongPress)
			.semantics { contentDescription = description },
		horizontalAlignment = if (isCircle) Alignment.CenterHorizontally else Alignment.Start,
	) {
		if (metrics.circle != null) CircleArt(card, metrics, transition) else RectangleArt(card, metrics, transition, focused)
		CardLabels(card.title, card.meta, metrics, focused, if (isCircle) TextAlign.Center else TextAlign.Start)
	}
}

/** Artwork without labels or focus, for a card that has not resolved yet. */
@Composable
fun PlaceholderCard(metrics: CardMetrics, modifier: Modifier = Modifier) {
	val size = metrics.circle ?: metrics.width
	val shape = if (metrics.circle != null) CircleShape else RoundedCornerShape(metrics.radius.px)
	Box(modifier.size(metrics.width.px, metrics.height.px), contentAlignment = Alignment.TopCenter) {
		Box(
			Modifier
				.size(size.px, metrics.artHeight.px)
				.clip(shape)
				.background(CrackflixTheme.colors.lift(.035f))
				.background(rememberStripes()),
		) {
			Text(
				metrics.tag,
				CrackflixType.AspectTag,
				if (metrics.circle != null) Modifier.align(Alignment.Center) else Modifier.padding(start = 11.px, top = 9.px),
				color = CrackflixTheme.colors.ink(.42f),
			)
		}
	}
}

@Composable
private fun CardLabels(title: String, meta: String?, metrics: CardMetrics, focused: Boolean, align: TextAlign) {
	val colors = CrackflixTheme.colors
	Column(Modifier.fillMaxWidth().height(metrics.labelHeight.px).padding(top = metrics.titleGap.px)) {
		Text(title, metrics.titleStyle, Modifier.fillMaxWidth(), color = colors.ink(if (focused) 1f else .88f), align = align)
		if (meta != null) {
			Text(
				meta,
				metrics.metaStyle,
				Modifier.fillMaxWidth().padding(top = metrics.metaGap.px),
				color = colors.ink(if (metrics.metaStyle.fontFamily == JetBrainsMono && metrics.width <= 196) .42f else .5f),
				align = align,
			)
		}
	}
}

@Composable
private fun RectangleArt(card: MediaCard, metrics: CardMetrics, transition: FocusTransition, focused: Boolean) {
	val shape = RoundedCornerShape(metrics.radius.px)
	val showDisc = focused && card.playable && metrics.width > metrics.artHeight
	Box(
		Modifier
			.size(metrics.width.px, metrics.artHeight.px)
			.focusRing(transition, shape, metrics.radius.px, FocusGlow.Card)
			.clip(shape),
	) {
		Artwork(card.art, Modifier.fillMaxSize(), tag = metrics.tag, title = card.title.takeUnless { showDisc }, tint = metrics.tint)
		if (showDisc) PlayDisc(if (metrics === Cards.Episode) 56 else 60, Modifier.align(Alignment.Center))
		CardBadges(card, metrics)
		ProgressStrip(card.progress, metrics.progressHeight.px, Modifier.align(Alignment.BottomStart))
	}
}

/** Badges in the corners of rectangular artwork, and Seerr's status bar along the bottom. */
@Composable
fun BoxScope.CardBadges(card: MediaCard, metrics: CardMetrics) {
	val isPoster = metrics.width < metrics.artHeight
	val inset = if (isPoster) 11.px else 10.px

	if (card.type != null) TypeBadge(card.type, Modifier.align(Alignment.TopStart).padding(start = 10.px, top = 10.px))
	when {
		card.favorite -> HeartBadge(26, Modifier.align(Alignment.TopEnd).padding(end = inset, top = inset))
		card.watched && CrackflixTheme.appearance.watchedIndicators ->
			WatchedBadge(22, Modifier.align(Alignment.TopEnd).padding(end = inset, top = inset))
	}
	if (card.unwatchedCount != null && card.unwatchedCount > 0 && CrackflixTheme.appearance.watchedIndicators) {
		CountBadge(card.unwatchedCount, Modifier.align(Alignment.BottomStart).padding(start = 11.px, bottom = 11.px))
	}
	if (card.status != null && card.status != RequestStatus.NotInLibrary && card.status != RequestStatus.Unknown) {
		StatusBar(card.status, Modifier.align(Alignment.BottomStart))
	}
}

@Composable
private fun CircleArt(card: MediaCard, metrics: CardMetrics, transition: FocusTransition) {
	val size = (metrics.circle ?: metrics.artHeight).px
	Box(Modifier.size(size)) {
		Box(
			Modifier
				.fillMaxSize()
				.focusRing(transition, CircleShape, CircleRadius, FocusGlow.Circle)
				.clip(CircleShape),
		) {
			Artwork(card.art, Modifier.fillMaxSize(), tint = metrics.tint)
			Box(Modifier.fillMaxSize().border(1.px, CrackflixTheme.colors.lift(.1f), CircleShape))
		}
		if (card.favorite) {
			Box(
				Modifier
					.align(Alignment.BottomEnd)
					.offset((-2).px, (-2).px)
					.size(41.px)
					.background(CrackflixTheme.colors.ground, CircleShape)
					.padding(2.5.px)
					.background(CrackflixPalette.Pink, CircleShape),
				contentAlignment = Alignment.Center,
			) {
				Icon(CrackflixIcons.Heart, 18.px, tint = CrackflixPalette.OnPink, filled = true)
			}
		}
	}
}

/** A progress bar along the bottom edge of artwork. */
@Composable
fun ProgressStrip(progress: Float?, height: Dp, modifier: Modifier = Modifier) {
	if (progress == null || progress <= 0f) return
	Box(modifier.fillMaxWidth().height(height).background(Color.Black.copy(alpha = .5f))) {
		Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().background(CrackflixTheme.appearance.accent.progress))
	}
}

/** The round play mark on the focused landscape card. */
@Composable
fun PlayDisc(size: Int, modifier: Modifier = Modifier) {
	Box(
		modifier.size(size.px).background(Color(0xFFF4F6FB).copy(alpha = .94f), CircleShape),
		contentAlignment = Alignment.Center,
	) {
		Icon(CrackflixIcons.Play, (size * .4f).px, tint = Color(0xFF0A0E18), strokeWidth = 2.4f, filled = true)
	}
}

@Composable
fun WatchedBadge(size: Int, modifier: Modifier = Modifier) {
	Box(modifier.size(size.px).background(CrackflixPalette.Green, CircleShape), contentAlignment = Alignment.Center) {
		Icon(CrackflixIcons.Check, (size * .64f).px, tint = CrackflixPalette.OnGreen, strokeWidth = 3f)
	}
}

@Composable
private fun HeartBadge(size: Int, modifier: Modifier = Modifier) {
	Box(
		modifier.size(size.px).background(CrackflixPalette.Pink.copy(alpha = .92f), CircleShape),
		contentAlignment = Alignment.Center,
	) {
		Icon(CrackflixIcons.Heart, (size * .58f).px, tint = CrackflixPalette.OnPink, filled = true)
	}
}

/** Number of unwatched episodes. */
@Composable
private fun CountBadge(count: Int, modifier: Modifier = Modifier) {
	Box(
		modifier.height(26.px).background(Color(0xFF06090F).copy(alpha = .78f), RoundedCornerShape(8.px)).padding(horizontal = 9.px),
		contentAlignment = Alignment.Center,
	) {
		Text(count.toString(), mono(500, 13), color = Color(0xFFF4F6FB).copy(alpha = .85f))
	}
}

/** Solid "Movie" or "TV Show" label, for lists that mix both. */
@Composable
fun TypeBadge(type: MediaType, modifier: Modifier = Modifier) {
	val isMovie = type == MediaType.Movie
	Box(
		modifier
			.height(25.px)
			.background(if (isMovie) CrackflixPalette.Cyan else CrackflixPalette.Violet, RoundedCornerShape(8.px))
			.padding(horizontal = 10.px),
		contentAlignment = Alignment.Center,
	) {
		Text(
			stringResource(if (isMovie) R.string.crackflix_type_movie else R.string.crackflix_type_series),
			rubik(500, 12),
			color = if (isMovie) CrackflixPalette.OnCyan else CrackflixPalette.OnViolet,
		)
	}
}

/** Look of a request state: label, icon and the two tones it is drawn in. */
@Immutable
class StatusLook internal constructor(val label: Int, val icon: CrackflixIcon, val color: Color, val text: Color, val fillAlpha: Float)

/** How [RequestStatus] is presented everywhere: poster bars, detail pages and lists. */
val RequestStatus.look: StatusLook
	get() = when (this) {
		RequestStatus.Unknown -> StatusLook(R.string.crackflix_status_unknown, CrackflixIcons.CircleHelp, Color.White, Color(0xFFB9BECB), .1f)
		RequestStatus.NotInLibrary ->
			StatusLook(R.string.crackflix_status_missing, CrackflixIcons.X, CrackflixPalette.Star, Color(0xFFF2CE7C), .2f)
		RequestStatus.Requested ->
			StatusLook(R.string.crackflix_status_requested, CrackflixIcons.Clock, CrackflixPalette.Star, Color(0xFFF2CE7C), .2f)
		RequestStatus.Approved ->
			StatusLook(R.string.crackflix_status_approved, CrackflixIcons.CheckCheck, CrackflixPalette.Violet, Color(0xFFBDB2F7), .22f)
		RequestStatus.Downloading ->
			StatusLook(R.string.crackflix_status_downloading, CrackflixIcons.Download, CrackflixPalette.Cyan, Color(0xFF9BDDF7), .2f)
		RequestStatus.PartiallyAvailable ->
			StatusLook(R.string.crackflix_status_partial, CrackflixIcons.CircleDot, CrackflixPalette.Cyan, Color(0xFF9BDDF7), .2f)
		RequestStatus.Available ->
			StatusLook(R.string.crackflix_status_available, CrackflixIcons.Check, CrackflixPalette.Green, Color(0xFF8FEEC0), .2f)
		RequestStatus.Declined ->
			StatusLook(R.string.crackflix_status_declined, CrackflixIcons.CircleX, CrackflixPalette.Rotten, Color(0xFFF5A39E), .2f)
		RequestStatus.Failed ->
			StatusLook(R.string.crackflix_status_failed, CrackflixIcons.TriangleAlert, CrackflixPalette.Rotten, Color(0xFFF5A39E), .2f)
	}

/** The tone of a chip that names the state. */
internal val RequestStatus.tone: ChipTone
	get() = when (this) {
		RequestStatus.Unknown -> ChipTone.Neutral
		RequestStatus.NotInLibrary, RequestStatus.Requested -> ChipTone.Amber
		RequestStatus.Approved -> ChipTone.Violet
		RequestStatus.Downloading, RequestStatus.PartiallyAvailable -> ChipTone.Cyan
		RequestStatus.Available -> ChipTone.Green
		RequestStatus.Declined, RequestStatus.Failed -> ChipTone.Red
	}

/** The tinted strip along the bottom of a poster that carries a request state. */
@Composable
fun StatusBar(status: RequestStatus, modifier: Modifier = Modifier, textStyle: TextStyle = mono(600, 11, 1, .12), padding: Dp = 9.px) {
	val look = status.look
	Column(modifier.fillMaxWidth()) {
		Box(Modifier.fillMaxWidth().height(1.px).background(look.color.copy(alpha = .34f)))
		Row(
			Modifier
				.fillMaxWidth()
				// Darkens the artwork first, so the tinted text keeps its contrast on any poster.
				.background(Color(0xFF0A0E18).copy(alpha = .62f))
				.background(look.color.copy(alpha = look.fillAlpha))
				.padding(padding),
			horizontalArrangement = Arrangement.spacedBy(7.px, Alignment.CenterHorizontally),
			verticalAlignment = Alignment.CenterVertically,
		) {
			Icon(look.icon, 13.px, tint = look.text)
			Text(stringResource(look.label), textStyle, color = look.text)
		}
	}
}

/** Content of a genre, studio or collection tile. */
@Immutable
data class TileCard(
	val id: String,
	val title: String,
	/** Shown under the title of tall tiles: "120 items". */
	val detail: String? = null,
	/** Artwork halves behind a tall tile, or the single fill behind a wide one. */
	val art: List<Art> = listOf(Art(seed = title)),
	/** Studio logo, shown above the title of wide tiles. */
	val logo: Art? = null,
)

/** Tile geometry in design pixels. */
enum class TileStyle(val width: Int, val height: Int, val radius: Int = 14) {
	/** Artwork with the label at the bottom. */
	Genre(318, 232),

	/** A logo above the name. */
	Studio(318, 190),
}

/** A genre or studio tile. */
@Composable
fun TileCardItem(card: TileCard, style: TileStyle, group: FocusGroup, modifier: Modifier = Modifier, onPress: () -> Unit) {
	val focused by group.isFocused(card.id)
	val transition = rememberFocusTransition(focused)
	val shape = RoundedCornerShape(style.radius.px)
	Box(
		modifier
			.focusScale(transition)
			.size(style.width.px, style.height.px)
			.focusItem(group, card.id)
			.pressable(onPress = onPress)
			.semantics { contentDescription = listOfNotNull(card.title, card.detail).joinToString() }
			.focusRing(transition, shape, style.radius.px, FocusGlow.Card)
			.clip(shape),
	) {
		if (style == TileStyle.Genre) GenreTileContent(card, focused) else StudioTileContent(card, focused)
		if (!focused) Box(Modifier.fillMaxSize().border(1.px, Color.White.copy(alpha = .07f), shape))
	}
}

@Composable
private fun BoxScope.GenreTileContent(card: TileCard, focused: Boolean) {
	val scrim = Color(0xFF06090F)
	Row(Modifier.fillMaxSize()) {
		card.art.forEach { Artwork(it, Modifier.weight(1f).fillMaxHeight()) }
	}
	Box(
		Modifier.fillMaxSize().background(
			Brush.verticalGradient(
				.3f to scrim.copy(alpha = if (focused) .15f else .2f),
				1f to scrim.copy(alpha = if (focused) .92f else .9f),
			),
		),
	)
	Column(Modifier.align(Alignment.BottomStart).padding(horizontal = 22.px).padding(bottom = 20.px)) {
		Text(card.title, rubik(600, 27, 1.1, -.014), color = Color(0xFFF4F6FB))
		if (card.detail != null) {
			Spacer(Modifier.height(8.px))
			Text(card.detail, mono(400, 14, 1, .08), color = Color(0xFFF4F6FB).copy(alpha = if (focused) .55f else .5f))
		}
	}
	if (focused) {
		Box(
			Modifier
				.align(Alignment.TopEnd)
				.padding(top = 16.px, end = 16.px)
				.size(38.px)
				.background(Color(0xFFF4F6FB).copy(alpha = .92f), RoundedCornerShape(11.px)),
			contentAlignment = Alignment.Center,
		) {
			Icon(CrackflixIcons.ArrowRight, 19.px, tint = Color(0xFF0A0E18), strokeWidth = 2.2f)
		}
	}
}

@Composable
private fun BoxScope.StudioTileContent(card: TileCard, focused: Boolean) {
	val art = card.art.firstOrNull()
	if (art?.url != null) {
		Artwork(art, Modifier.fillMaxSize(), tint = ArtTint.Studio)
	} else {
		Box(Modifier.fillMaxSize().background(artworkTint(art?.hue ?: 216, ArtTint.Studio)).background(rememberStripes()))
	}
	Box(Modifier.fillMaxSize().background(Color(0xFF06090F).copy(alpha = if (focused) .32f else .5f)))
	Column(
		Modifier.align(Alignment.Center).padding(horizontal = 20.px),
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(14.px),
	) {
		if (card.logo != null) LogoArtwork(card.logo, Modifier.size(150.px, 60.px), Alignment.Center) {}
		Text(card.title, rubik(600, 21, 1.15, -.012), color = Color(0xFFF4F6FB), maxLines = 2, align = TextAlign.Center)
	}
}

/** What TalkBack says for a card: title, meta and every badge drawn on it. */
@Composable
fun cardDescription(card: MediaCard): String = listOfNotNull(
	card.type?.let { stringResource(if (it == MediaType.Movie) R.string.crackflix_type_movie else R.string.crackflix_type_series) },
	card.title,
	card.meta,
	if (card.watched) stringResource(R.string.crackflix_state_watched) else null,
	if (card.favorite) stringResource(R.string.crackflix_state_favorite) else null,
	card.unwatchedCount?.takeIf { it > 0 }?.let { stringResource(R.string.crackflix_state_unwatched, it) },
	card.status?.takeIf { it != RequestStatus.Unknown }?.let { stringResource(it.look.label) },
).joinToString()
