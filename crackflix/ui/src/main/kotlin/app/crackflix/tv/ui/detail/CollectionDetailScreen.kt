package app.crackflix.tv.ui.detail

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.DetailPage
import app.crackflix.tv.ui.component.FactPanel
import app.crackflix.tv.ui.component.FactRow
import app.crackflix.tv.ui.component.ProgressBar
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.Fact
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik
import kotlin.math.roundToInt

/** Everything the page of a collection shows. */
@Immutable
data class CollectionDetailState(
	val breadcrumb: List<String>,
	val info: TitleInfo,
	val actions: List<DetailAction>,
	/** Facts in the panel at the right, such as the number of titles and their total length. */
	val facts: List<Fact> = emptyList(),
	/** Watched fraction of the whole collection, 0 to 1. */
	val watched: Float? = null,
	/** The titles of the collection, in one row per kind, followed by related rows. */
	val rows: List<MediaRow> = emptyList(),
	/** Sheets by the id of the action or menu option that opens them. */
	val sheets: Map<String, DetailSheet> = emptyMap(),
	/** Change it to start over at the primary action, such as after playback. */
	val visit: Int = 0,
)

/** A collection of titles, laid out like a movie. */
@Composable
fun CollectionDetailScreen(state: CollectionDetailState, actions: DetailActions, modifier: Modifier = Modifier) = key(state.visit) {
	val sheet = rememberOpenSheet()
	val hero = Section(HeroSection, HeroHeight, canFocus = canFocusHero(state.actions)) {
		TitleHero(
			info = state.info,
			actions = state.actions,
			onAction = state.sheets.opener(sheet, actions.onAction),
			panel = if (state.facts.isEmpty() && state.watched == null) null else ({ CollectionPanel(state.facts, state.watched) }),
		)
	}
	DetailPage(state.info.backdrop, state.breadcrumb, listOf(hero) + detailRows(state.rows, actions.onCard), modifier)
	DetailSheets(state.sheets, sheet, state.info.title, actions)
}

@Composable
private fun CollectionPanel(facts: List<Fact>, watched: Float?) {
	FactPanel(stringResource(R.string.crackflix_detail_collection)) {
		if (watched != null) {
			Text(
				stringResource(R.string.crackflix_detail_collection_progress, (watched * 100).roundToInt()),
				rubik(500, 20, 1.3),
				Modifier.padding(top = 20.px, bottom = 14.px),
			)
			ProgressBar(watched, Modifier.fillMaxWidth(), height = 5)
		}
		Spacer(Modifier.height(22.px))
		facts.forEach { FactRow(it.label, it.value, icon = it.icon) }
	}
}
