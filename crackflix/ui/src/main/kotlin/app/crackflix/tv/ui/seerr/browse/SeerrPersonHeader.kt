package app.crackflix.tv.ui.seerr.browse

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.crackflix.tv.ui.component.Breadcrumb
import app.crackflix.tv.ui.component.GlassPanel
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.detail.PersonFact
import app.crackflix.tv.ui.image.ArtTint
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Portrait, name, facts and biography above the credits. Nothing in it can be focused. */
@Composable
internal fun SeerrPersonHeader(state: SeerrPersonState) {
	val colors = CrackflixTheme.colors
	Breadcrumb(state.breadcrumb, Modifier.padding(start = 164.px, top = 96.px))
	Row(Modifier.fillMaxWidth().padding(start = 164.px, top = 140.px, end = 56.px), Arrangement.spacedBy(32.px)) {
		Artwork(
			state.portrait ?: Art(seed = state.name),
			Modifier.size(182.px).clip(CircleShape).border(1.px, colors.lift(.13f), CircleShape),
			tint = ArtTint.Cast,
		)
		Column(Modifier.weight(1f), Arrangement.spacedBy(18.px)) {
			Row(
				Modifier.fillMaxWidth().heightIn(min = 108.px),
				horizontalArrangement = Arrangement.spacedBy(28.px),
				verticalAlignment = Alignment.CenterVertically,
			) {
				Column(Modifier.weight(1f), Arrangement.spacedBy(14.px)) {
					val style = if (state.name.length > LongName) rubik(600, 32, 1.1, -.014) else CrackflixType.PageTitle
					Text(state.name, style, Modifier.semantics { heading() }, maxLines = if (state.name.length > LongName) 2 else 1)
					if (state.summary.isNotEmpty()) Summary(state.summary)
				}
				if (state.facts.isNotEmpty()) FactColumns(state.facts.take(MaxFacts), Modifier.padding(top = 24.px))
			}
			if (state.biography != null) {
				Text(state.biography, rubik(400, 16, 1.55), Modifier.width(1100.px), color = colors.ink(.62f), maxLines = 3)
			}
		}
	}
}

@Composable
private fun Summary(parts: List<String>) {
	val colors = CrackflixTheme.colors
	val style = mono(400, 14, 1, .1)
	Row(horizontalArrangement = Arrangement.spacedBy(12.px)) {
		parts.forEachIndexed { index, part ->
			if (index > 0) Text("·", style, color = colors.ink(.18f))
			Text(part.uppercase(), style, color = colors.ink(.45f))
		}
	}
}

/** The panel is as wide as its facts, so a missing one leaves no hole. */
@Composable
private fun FactColumns(facts: List<PersonFact>, modifier: Modifier = Modifier) {
	val weak = SpanStyle(color = CrackflixTheme.colors.ink(.5f))
	GlassPanel(modifier, radius = 20, fill = .05f) {
		Row(Modifier.padding(horizontal = 25.px, vertical = 21.px), Arrangement.spacedBy(20.px)) {
			facts.forEach { fact ->
				Column(Modifier.width(200.px), Arrangement.spacedBy(9.px)) {
					Kicker(fact.label, size = 10.5)
					val value = buildAnnotatedString {
						append(fact.value)
						if (fact.note != null) withStyle(weak) { append(" (${fact.note})") }
					}
					Text(value, rubik(500, 17, 1.3))
				}
			}
		}
	}
}

private const val MaxFacts = 4

/** Names with more letters than this get a smaller size and two lines beside the panel. */
private const val LongName = 22
