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
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.CardMetrics
import app.crackflix.tv.ui.component.Cards
import app.crackflix.tv.ui.component.DetailPage
import app.crackflix.tv.ui.component.FactPanel
import app.crackflix.tv.ui.component.FactRow
import app.crackflix.tv.ui.component.LocalPageGroup
import app.crackflix.tv.ui.component.MediaRowView
import app.crackflix.tv.ui.component.RowPlacement
import app.crackflix.tv.ui.component.RowTitleGap
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Section
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.component.gap
import app.crackflix.tv.ui.component.rememberRowGroup
import app.crackflix.tv.ui.component.rowHeight
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.MediaCard
import app.crackflix.tv.ui.model.MediaRow
import app.crackflix.tv.ui.model.RowStyle
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.model.VersionInfo
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything a movie page shows. */
@Immutable
data class MovieDetailState(
	val breadcrumb: List<String>,
	val info: TitleInfo,
	val actions: List<DetailAction>,
	val version: VersionInfo? = null,
	/** Cast and related titles. */
	val rows: List<MediaRow> = emptyList(),
	/** Sheets by the id of the action or menu option that opens them. [VersionsSheet] belongs to the button in the version panel. */
	val sheets: Map<String, DetailSheet> = emptyMap(),
	/** Change it to start over at the primary action, such as after playback. */
	val visit: Int = 0,
)

/** A movie in the library. */
@Composable
fun MovieDetailScreen(state: MovieDetailState, actions: DetailActions, modifier: Modifier = Modifier) = key(state.visit) {
	val sheet = rememberOpenSheet()
	val onAction = state.sheets.opener(sheet, actions.onAction)
	val panelKeys = state.version.panelKeys
	val hero = Section(HeroSection, HeroHeight, canFocus = canFocusHero(state.actions, panelKeys)) {
		TitleHero(
			info = state.info,
			actions = state.actions,
			onAction = onAction,
			panelKeys = panelKeys,
			panel = state.version?.let { version -> { group -> VersionPanel(version, group, { onAction(VersionsSheet) }) } },
		)
	}
	DetailPage(state.info.backdrop, state.breadcrumb, listOf(hero) + detailRows(state.rows, actions.onCard), modifier)
	DetailSheets(state.sheets, sheet, state.info.title, actions)
}

/**
 * Turns the rows below a hero into sections of the page. Rows without cards are left out, unless they are still loading.
 *
 * @param spacing space below each row.
 * @param metrics card geometry, for pages that draw a row style at another size.
 * @param gap space between the cards.
 */
fun detailRows(
	rows: List<MediaRow>,
	onCard: (MediaRow, MediaCard) -> Unit,
	spacing: Int = 35,
	metrics: (RowStyle) -> CardMetrics = Cards::of,
	gap: (RowStyle) -> Int = { it.gap },
	titleGap: Int = RowTitleGap,
	onEndReached: (MediaRow) -> Unit = {},
): List<Section> = rows.filter { it.cards.isNotEmpty() || it.isLoading }.map { row ->
	val card = metrics(row.style)
	Section(row.id, card.rowHeight - RowTitleGap + titleGap + spacing, canFocus = row.cards.isNotEmpty()) {
		val group = rememberRowGroup(row)
		val placed = Modifier.focusItem(LocalPageGroup.current, row.id, group)
		MediaRowView(
			row, group, RowPlacement.Detail, placed, card, gap(row.style), titleGap, onEndReached = { onEndReached(row) },
		) { onCard(row, it) }
	}
}

/** The controls of a [VersionPanel]. */
internal val VersionInfo?.panelKeys: List<String> get() = if (this?.others != null) listOf(VersionsSheet) else emptyList()

/** Which file will play and how, with a way to pick another one. */
@Composable
internal fun VersionPanel(version: VersionInfo, group: FocusGroup, onVersions: () -> Unit, modifier: Modifier = Modifier) {
	val label = stringResource(R.string.crackflix_detail_version)
	FactPanel(label, modifier.focusGroup(group, FocusLayout.Column), version.playMethod, version.playMethodTone) {
		Text(version.name, rubik(500, 20, 1.3), Modifier.padding(top = 20.px))
		if (version.format != null) {
			Text(version.format, mono(400, 14, 1, .04), Modifier.padding(top = 6.px), color = CrackflixTheme.colors.ink(.45f))
		}
		Spacer(Modifier.height(22.px))
		version.facts.forEach { FactRow(it.label, it.value, icon = it.icon) }
		if (version.others != null) {
			SecondaryButton(
				version.others,
				group,
				VersionsSheet,
				Modifier.fillMaxWidth().padding(top = 9.px),
				icon = CrackflixIcons.Layers,
				size = ButtonSize.Small,
				onPress = onVersions,
			)
		}
	}
}
