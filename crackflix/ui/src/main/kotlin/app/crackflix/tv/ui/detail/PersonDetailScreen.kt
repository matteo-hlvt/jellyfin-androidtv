package app.crackflix.tv.ui.detail

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DetailPage
import app.crackflix.tv.ui.component.GlassPanel
import app.crackflix.tv.ui.component.Kicker
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything a person page shows. */
@Immutable
data class PersonDetailState(
	val breadcrumb: List<String>,
	val name: String,
	val portrait: Art? = null,
	/** Picture of a title the person is known for, behind the page. */
	val backdrop: Art? = null,
	/** The line below the name: role and number of credits. */
	val summary: List<String> = emptyList(),
	/** Up to four facts in the panel: birth date, birthplace, department and best known titles. */
	val facts: List<PersonFact> = emptyList(),
	val biography: String? = null,
	val actions: List<DetailAction> = emptyList(),
	/** Movies, shows and episodes in the library, then titles from elsewhere. */
	val rows: List<MediaRow> = emptyList(),
	/** Sheets by the id of the action that opens them. */
	val sheets: Map<String, DetailSheet> = emptyMap(),
)

/** One fact about a person. [note] follows the value in a weaker tone, such as an age. */
@Immutable
data class PersonFact(val label: String, val value: String, val note: String? = null)

/** An actor or crew member. Focus starts on their first title. */
@Composable
fun PersonDetailScreen(state: PersonDetailState, actions: DetailActions, modifier: Modifier = Modifier) {
	val sheet = rememberOpenSheet()
	val rows = detailRows(state.rows, actions.onCard, spacing = 23)
	val hero = Section(HeroSection, PersonHeroHeight, canFocus = canFocusHero(state.actions)) {
		PersonHero(state, state.sheets.opener(sheet, actions.onAction))
	}
	val empty = Section("empty", height = 80, canFocus = false) {
		Text(
			stringResource(R.string.crackflix_detail_person_empty, state.name),
			rubik(400, 20, 1.3),
			Modifier.padding(start = 164.px, end = 96.px),
			color = CrackflixTheme.colors.ink(.5f),
		)
	}
	DetailPage(
		backdrop = state.backdrop,
		breadcrumb = state.breadcrumb,
		sections = listOf(hero) + rows.ifEmpty { listOf(empty) },
		modifier = modifier,
		keyline = PersonHeroHeight,
		initialSection = rows.firstOrNull { it.canFocus }?.id,
	)
	DetailSheets(state.sheets, sheet, state.name, actions)
}

/** Height of the hero on person pages, where the first row starts. */
internal const val PersonHeroHeight = 561

@Composable
private fun PersonHero(state: PersonDetailState, onAction: (String) -> Unit) {
	val lines = if (state.facts.isEmpty()) 6 else 3
	val biography = rememberReadMore(state.biography, rubik(400, 19, 1.5), width = 1120, maxLines = lines)
	HeroRegions(state.actions, panelKeys = emptyList(), overview = biography.group) { actionGroup, _ ->
		HeroPoster(state.portrait, state.name, Modifier.padding(start = 164.px, top = 148.px), height = 377)
		Column(Modifier.padding(start = 512.px, top = 148.px).width(1228.px)) {
			Text(state.name, CrackflixType.Display, Modifier.semantics { heading() })
			if (state.summary.isNotEmpty()) PersonSummary(state.summary, Modifier.padding(top = 10.px))
			if (state.facts.isNotEmpty()) PersonFacts(state.facts, Modifier.padding(top = 10.px))
			ReadMoreText(biography, state.name, Modifier.padding(top = 10.px), CrackflixTheme.colors.ink(.7f))
			ActionRow(state.actions, actionGroup, onAction, Modifier.padding(top = 8.px))
		}
	}
}

@Composable
private fun PersonSummary(parts: List<String>, modifier: Modifier = Modifier) {
	val colors = CrackflixTheme.colors
	val style = mono(400, 15, 1, .1)
	Row(modifier, Arrangement.spacedBy(14.px)) {
		parts.forEachIndexed { index, part ->
			if (index > 0) Text("·", style, color = colors.ink(.18f))
			Text(part.uppercase(), style, color = colors.ink(.45f))
		}
	}
}

@Composable
private fun PersonFacts(facts: List<PersonFact>, modifier: Modifier = Modifier) {
	val weak = SpanStyle(color = CrackflixTheme.colors.ink(.5f))
	GlassPanel(modifier.width(1120.px), radius = 20, fill = .05f) {
		Row(Modifier.padding(horizontal = 25.px, vertical = 17.px), Arrangement.spacedBy(22.px)) {
			repeat(4) { column ->
				Box(Modifier.weight(1f)) {
					val fact = facts.getOrNull(column) ?: return@Box
					Column(Modifier, Arrangement.spacedBy(9.px)) {
						Kicker(fact.label, size = 10.5)
						val value = buildAnnotatedString {
							append(fact.value)
							if (fact.note != null) withStyle(weak) { append(" (${fact.note})") }
						}
						Text(value, rubik(500, 18, 1.3))
					}
				}
			}
		}
	}
}
