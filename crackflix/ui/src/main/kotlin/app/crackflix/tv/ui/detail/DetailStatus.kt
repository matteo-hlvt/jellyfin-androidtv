package app.crackflix.tv.ui.detail

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Backdrop
import app.crackflix.tv.ui.component.BackdropStyle
import app.crackflix.tv.ui.component.BottomFade
import app.crackflix.tv.ui.component.Breadcrumb
import app.crackflix.tv.ui.component.CardMetrics
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.NoticePanel
import app.crackflix.tv.ui.component.PlaceholderCard
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.focus.FocusScreen
import app.crackflix.tv.ui.focus.rememberScreenFocus
import app.crackflix.tv.ui.image.rememberStripes
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.model.NoticeKind
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.px

/** The kind of page that is loading. Its placeholders sit where the content will appear. */
enum class DetailLayout { Movie, Series, Episode, Person }

/** Stands in for a detail page until its title has loaded. [breadcrumb] can already name what the user picked. */
@Composable
fun DetailLoadingScreen(layout: DetailLayout, breadcrumb: List<String>, modifier: Modifier = Modifier) {
	val label = stringResource(R.string.crackflix_detail_loading)
	StatusPage(breadcrumb, layout.breadcrumbTop, modifier) {
		Box(Modifier.fillMaxSize().clipToBounds().clearAndSetSemantics { contentDescription = label }) {
			when (layout) {
				DetailLayout.Movie -> MoviePlaceholder()
				DetailLayout.Series -> SeriesPlaceholder()
				DetailLayout.Episode -> EpisodePlaceholder()
				DetailLayout.Person -> PersonPlaceholder()
			}
		}
	}
}

/** Why a detail page has nothing to show. */
enum class DetailProblem { Failed, Offline, SignedOut, Removed }

/**
 * Takes the place of a detail page that could not be loaded.
 *
 * @param onSignIn is the way on when the server [no longer accepts the sign-in][DetailProblem.SignedOut].
 * @param onBack leaves the page. It is the only way on when the title was [removed][DetailProblem.Removed].
 */
@Composable
fun DetailProblemScreen(
	problem: DetailProblem,
	breadcrumb: List<String>,
	onRetry: () -> Unit,
	onSignIn: () -> Unit,
	onBack: () -> Unit,
	modifier: Modifier = Modifier,
) {
	val notice = when (problem) {
		DetailProblem.Failed -> Notice(
			NoticeKind.Error,
			stringResource(R.string.crackflix_detail_failed_title),
			stringResource(R.string.crackflix_detail_failed_message),
			stringResource(R.string.crackflix_detail_retry),
		)

		DetailProblem.Offline -> Notice(
			NoticeKind.Offline,
			stringResource(R.string.crackflix_detail_offline_title),
			stringResource(R.string.crackflix_detail_offline_message),
			stringResource(R.string.crackflix_detail_retry),
		)

		DetailProblem.SignedOut -> Notice(
			NoticeKind.Locked,
			stringResource(R.string.crackflix_detail_signed_out_title),
			stringResource(R.string.crackflix_detail_signed_out_message),
			stringResource(R.string.crackflix_detail_sign_in),
		)

		DetailProblem.Removed -> Notice(
			NoticeKind.Empty,
			stringResource(R.string.crackflix_detail_removed_title),
			stringResource(R.string.crackflix_detail_removed_message),
			stringResource(R.string.crackflix_detail_go_back),
		)
	}
	StatusPage(breadcrumb, breadcrumbTop = 96, modifier) {
		NoticePanel(
			notice,
			Modifier.padding(start = RailWidth.px),
			onAction = when (problem) {
				DetailProblem.Failed, DetailProblem.Offline -> onRetry
				DetailProblem.SignedOut -> onSignIn
				DetailProblem.Removed -> onBack
			},
		)
	}
}

/** The detail shell without content. */
@Composable
internal fun StatusPage(
	breadcrumb: List<String>,
	breadcrumbTop: Int,
	modifier: Modifier = Modifier,
	content: @Composable BoxScope.() -> Unit,
) {
	FocusScreen(rememberScreenFocus("content"), modifier) {
		Backdrop(null, BackdropStyle.Detail)
		content()
		if (breadcrumb.isNotEmpty()) Breadcrumb(breadcrumb, Modifier.padding(start = 164.px, top = breadcrumbTop.px))
		BottomFade()
	}
}

private val DetailLayout.breadcrumbTop: Int
	get() = if (this == DetailLayout.Series || this == DetailLayout.Episode) TitleBreadcrumbTop else 96

@Composable
private fun MoviePlaceholder() {
	Block(164, 148, 302, 452, radius = 16)
	Block(512, 148, 430, 114, radius = 12)
	Lines(512, 280, 380, 18)
	Block(512, 318, 420, 38)
	Lines(512, 380, 760, 19, count = 3, pitch = 31)
	ActionBlocks(512, 496)
	Block(1398, 148, 442, 452, radius = 18)
	RowPlaceholder(HeroHeight, Cards.Cast, gap = 30)
}

@Composable
private fun SeriesPlaceholder() {
	Block(164, 145, 472, 122, radius = 12)
	Lines(164, 287, 640, 18)
	Block(164, 325, 428, 38)
	Lines(164, 394, 860, 19, count = 2, pitch = 30)
	ActionBlocks(164, 484)
	repeat(4) { Lines(164 + it * 274, 584, 170, 16) }
	Block(1540, 120, 302, 452, radius = 16)
	Block(164, 656, 620, 42, radius = 11)
	Strip(y = 720, EpisodeGap) { repeat(5) { EpisodePlaceholderCard() } }
}

@Composable
private fun EpisodePlaceholder() {
	Block(164, 150, 302, 86, radius = 12)
	Block(164, 258, 560, 52)
	Lines(164, 331, 420, 18)
	Block(164, 369, 600, 38)
	Lines(164, 436, 800, 19, count = 2, pitch = 30)
	ActionBlocks(164, 522)
	Block(1398, 150, 442, 451, radius = 18)
	RowPlaceholder(EpisodeHeroHeight, EpisodeCast, EpisodeCastGap)
}

@Composable
private fun PersonPlaceholder() {
	Block(164, 148, 302, 377, radius = 16)
	Block(512, 152, 420, 48)
	Lines(512, 215, 520, 15)
	Block(512, 240, 1120, 77, radius = 20)
	Lines(512, 334, 1100, 19, count = 3, pitch = 28)
	Block(512, 421, 230, 62, radius = 15)
	RowPlaceholder(PersonHeroHeight, Cards.Poster, gap = 22)
}

/** A primary button with a supporting one and three icon buttons. */
@Composable
private fun ActionBlocks(x: Int, y: Int) {
	Block(x, y, 240, 62, radius = 15)
	Block(x + 252, y, 130, 62, radius = 15)
	repeat(3) { Block(x + 394 + it * 74, y, 62, 62, radius = 15) }
}

@Composable
private fun RowPlaceholder(y: Int, metrics: CardMetrics, gap: Int) {
	Lines(164, y + 2, 180, 24)
	Strip(y + 48, gap) { repeat(8) { PlaceholderCard(metrics) } }
}

/** Cards that run off the end of the page. */
@Composable
private fun Strip(y: Int, gap: Int, content: @Composable () -> Unit) {
	Row(Modifier.offset(164.px, y.px).wrapContentWidth(Alignment.Start, unbounded = true), Arrangement.spacedBy(gap.px)) { content() }
}

/** Lines of text. The last one is shorter, as the end of a paragraph would be. */
@Composable
private fun Lines(x: Int, y: Int, width: Int, height: Int, count: Int = 1, pitch: Int = 0) {
	repeat(count) { line ->
		val length = if (count > 1 && line == count - 1) width * 2 / 3 else width
		Block(x, y + line * pitch, length, height, radius = 6)
	}
}

/** A striped surface at a fixed place on the page, in design pixels. */
@Composable
private fun Block(x: Int, y: Int, width: Int, height: Int, radius: Int = 10) {
	Box(
		Modifier
			.offset(x.px, y.px)
			.size(width.px, height.px)
			.clip(RoundedCornerShape(radius.px))
			.background(CrackflixTheme.colors.lift(.05f))
			.background(rememberStripes(alpha = .025f)),
	)
}

/** The placeholder of an episode in the strip of a season. */
@Composable
internal fun EpisodePlaceholderCard() {
	Column {
		PlaceholderCard(EpisodeArt)
		Box(Modifier.padding(top = 16.px).size(210.px, 18.px).background(CrackflixTheme.colors.lift(.05f), RoundedCornerShape(6.px)))
		Box(Modifier.padding(top = 12.px).size(320.px, 14.px).background(CrackflixTheme.colors.lift(.035f), RoundedCornerShape(6.px)))
	}
}
