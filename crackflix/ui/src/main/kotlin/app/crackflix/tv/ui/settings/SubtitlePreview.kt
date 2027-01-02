package app.crackflix.tv.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextAlign
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.cssLinearGradient
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Two lines of subtitles over a scene with dark and bright parts, because a style has to be readable on both. */
@Composable
internal fun SubtitlePreview(look: SubtitleLook, modifier: Modifier = Modifier) {
	val shape = RoundedCornerShape(18.px)
	val sample = stringResource(R.string.crackflix_settings_subtitle_sample)
	val style = rubik(if (look.isBold) 700 else 400, look.size, 1.3)
	val outline = with(LocalDensity.current) { (look.size * .12f).px.toPx() }
	Box(
		modifier.clip(shape).background(Scene).border(1.px, CrackflixTheme.colors.lift(.12f), shape),
		contentAlignment = Alignment.BottomCenter,
	) {
		Box(
			Modifier
				.padding(bottom = 26.px)
				.background(look.background, RoundedCornerShape(6.px))
				.padding(horizontal = 18.px, vertical = 6.px),
		) {
			if (look.outline.alpha > 0f) {
				val stroke = style.copy(drawStyle = Stroke(outline, join = StrokeJoin.Round))
				Text(sample, stroke, Modifier.clearAndSetSemantics {}, look.outline, maxLines = 2, align = TextAlign.Center)
			}
			Text(sample, style, color = look.color, maxLines = 2, align = TextAlign.Center)
		}
	}
}

/** Night on one side, a lit window on the other. */
private val Scene = cssLinearGradient(
	102f,
	0f to Color(0xFF0B1220),
	.34f to Color(0xFF1E3550),
	.62f to Color(0xFF8A6A4C),
	.82f to Color(0xFFE6CFA4),
	1f to Color(0xFFB98A58),
)
