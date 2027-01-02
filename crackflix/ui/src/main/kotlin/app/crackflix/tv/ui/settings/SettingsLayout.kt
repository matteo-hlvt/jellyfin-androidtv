package app.crackflix.tv.ui.settings

import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.model.Notice
import app.crackflix.tv.ui.theme.CrackflixAccent
import kotlin.math.abs

/** Dimensions of a row, in design pixels. */
internal enum class RowStyle(
	val title: Number,
	val detail: Number,
	val padding: Int,
	val radius: Int,
	private val tall: Int,
	private val short: Int,
	/** From the top of a group's title to its first block. */
	val titleHeight: Int,
	/** Between two groups. */
	val groupGap: Int,
) {
	/** Part of a panel, in a pane with one column. */
	Panel(19, 15, 27, 17, 86, 74, 31, 44),

	/** A card of its own in the wide column. */
	Wide(18, 14, 25, 14, 86, 86, 29, 34),

	/** A card of its own in the narrow column. */
	Narrow(17, 13.5, 23, 14, 82, 76, 29, 30),
	;

	fun height(row: SettingsRow): Int = if (row.detail != null || row is UsageRow) tall else short
}

/** Something placed on the pane. Positions are design pixels from the start and top of the pane. */
internal sealed interface PaneElement {
	val x: Int
	val y: Int
	val width: Int
	val height: Int
}

internal data class PaneTitle(val text: String, override val x: Int, override val y: Int, override val width: Int) : PaneElement {
	override val height: Int get() = 11
}

/** The panel behind the rows of a one-column pane. */
internal data class PanePanel(override val x: Int, override val y: Int, override val width: Int, override val height: Int) : PaneElement

/** A control inside a unit. [center] is its horizontal middle. */
internal data class PaneStop(val key: String, val center: Int)

/**
 * A row, card or strip of controls: what one press of Up or Down moves past.
 *
 * @property stops controls from start to end. Empty for content that can only be read.
 * @property home the control focus lands on when it comes from above or below.
 */
internal data class PaneUnit(
	val content: UnitContent,
	override val x: Int,
	override val y: Int,
	override val width: Int,
	override val height: Int,
	val stops: List<PaneStop> = emptyList(),
	val home: String? = null,
) : PaneElement {
	val bottom: Int get() = y + height
	val center: Int get() = y + height / 2
}

internal sealed interface UnitContent {
	data class Row(val row: SettingsRow, val style: RowStyle, val hasDivider: Boolean) : UnitContent
	data class Block(val block: SettingsBlock) : UnitContent
	data class Change(val change: SettingsChange) : UnitContent
	data class Banner(val notice: Notice) : UnitContent
}

/** Knows where everything on a pane is, so it can scroll and move focus without measuring anything. */
internal class PaneLayout(
	val elements: List<PaneElement>,
	val height: Int,
	/** Stays above the scrolling elements. */
	val pinned: SettingsBlock? = null,
) {
	/** Height of the part that scrolls. */
	val viewport: Int = if (pinned != null) Viewport - PinnedHeight else Viewport

	/** How far to scroll so [unit] holds still at the pivot, or as close as the content allows. */
	fun scrollFor(unit: PaneUnit): Int = (unit.y - Pivot).coerceIn(0, (height - viewport).coerceAtLeast(0))

	private val units = elements.filterIsInstance<PaneUnit>().filter { it.stops.isNotEmpty() }

	/** All controls, from top to bottom in the first column and then in the second. */
	val keys: List<String> = units.flatMap { unit -> unit.stops.map { it.key } }

	/** The control to start on. */
	val entry: String? get() = units.minByOrNull { it.y }?.home

	fun unitOf(key: String): PaneUnit? = units.firstOrNull { unit -> unit.stops.any { it.key == key } }

	/** The control one press away from [key], or null at the edge of the pane. [move] is as on a left-to-right screen. */
	fun next(key: String, move: Move): String? {
		val unit = unitOf(key) ?: return null
		val index = unit.stops.indexOfFirst { it.key == key }
		return when (move) {
			Move.Left -> unit.stops.getOrNull(index - 1)?.key ?: beside(unit) { it.x + it.width <= unit.x }
			Move.Right -> unit.stops.getOrNull(index + 1)?.key ?: beside(unit) { it.x >= unit.x + unit.width }
			Move.Up -> stacked(unit, unit.stops[index].center) { unit.y - it.bottom }
			Move.Down -> stacked(unit, unit.stops[index].center) { it.y - unit.bottom }
		}
	}

	private inline fun beside(unit: PaneUnit, isCandidate: (PaneUnit) -> Boolean): String? =
		units.filter(isCandidate).minByOrNull { abs(it.center - unit.center) }?.home

	/** Prefers what is right above or below the control and falls back to the other column. */
	private inline fun stacked(unit: PaneUnit, center: Int, crossinline distance: (PaneUnit) -> Int): String? = units
		.filter { distance(it) >= 0 && it.x < unit.x + unit.width && unit.x < it.x + it.width }
		.minWithOrNull(compareBy({ center !in it.x..it.x + it.width }, { distance(it) }))
		?.home

	companion object {
		const val Width = 1306
		const val StartWidth = 806
		const val EndWidth = 470

		/** Height of the pane between the page title and the footer. */
		const val Viewport = 836

		/** Where the focused row holds still, from the top of the pane. */
		const val Pivot = 150

		/** Height of a pinned block with the space below it. */
		const val PinnedHeight = 270
	}
}

/** Places the content of [pane]. */
internal fun layoutPane(pane: SettingsPane): PaneLayout = PaneLayoutBuilder(pane).build()

private class PaneLayoutBuilder(private val pane: SettingsPane) {
	private val elements = mutableListOf<PaneElement>()
	private val hasColumns = pane.end.isNotEmpty()
	private val pinned = pane.header as? SubtitlePreviewBlock

	fun build(): PaneLayout {
		var top = 0
		pane.notice?.let { notice ->
			val stops = listOfNotNull(notice.action?.let { PaneStop(NoticeKey, PaneLayout.Width - 100) })
			add(UnitContent.Banner(notice), 0, 0, PaneLayout.Width, 112, stops, NoticeKey)
			top = 112 + SectionGap
		}
		pane.header?.takeIf { it != pinned }?.let { header ->
			val bottom = placeBlock(header, 0, top, PaneLayout.Width)
			top = (bottom + HeaderGap).coerceAtLeast(top + ColumnTop)
		}
		val bottom = if (hasColumns) {
			maxOf(
				placeColumn(pane.groups, 0, top, PaneLayout.StartWidth, RowStyle.Wide),
				placeColumn(pane.end, PaneLayout.StartWidth + 30, top, PaneLayout.EndWidth, RowStyle.Narrow),
			)
		} else {
			placeColumn(pane.groups, 0, top, PaneLayout.Width, RowStyle.Panel)
		}
		return PaneLayout(letLongTextScroll(elements), maxOf(bottom, top - HeaderGap), pinned)
	}

	private fun placeColumn(groups: List<SettingsGroup>, x: Int, top: Int, width: Int, style: RowStyle): Int {
		var y = top
		groups.forEachIndexed { index, group ->
			if (index > 0) y += style.groupGap
			if (group.title != null) {
				elements += PaneTitle(group.title, x, y, width)
				y += style.titleHeight
			}
			y = if (style == RowStyle.Panel) placePanels(group.blocks, x, y, width) else placeCards(group.blocks, x, y, width, style)
		}
		return y
	}

	private fun placeCards(blocks: List<SettingsBlock>, x: Int, top: Int, width: Int, style: RowStyle): Int {
		var y = top
		blocks.forEach { block ->
			y = if (block is SettingsRow) placeRow(block, x, y, width, style, hasDivider = false) else placeBlock(block, x, y, width)
			y += CardGap
		}
		return if (blocks.isEmpty()) y else y - CardGap
	}

	/** Puts rows that follow each other on one panel. */
	private fun placePanels(blocks: List<SettingsBlock>, x: Int, top: Int, width: Int): Int {
		var y = top
		var index = 0
		while (index < blocks.size) {
			if (index > 0) y += PanelGap
			val block = blocks[index]
			if (block !is SettingsRow) {
				y = placeBlock(block, x, y, width)
				index++
				continue
			}
			val rows = blocks.drop(index).takeWhile { it is SettingsRow }.map { it as SettingsRow }
			val panel = elements.size
			var bottom = y + 1
			rows.forEachIndexed { row, content ->
				val hasDivider = row < rows.lastIndex
				bottom = placeRow(content, x, bottom, width, RowStyle.Panel, hasDivider) + if (hasDivider) 1 else 0
			}
			elements.add(panel, PanePanel(x, y, width, bottom + 1 - y))
			y = bottom + 1
			index += rows.size
		}
		return y
	}

	private fun placeRow(row: SettingsRow, x: Int, y: Int, width: Int, style: RowStyle, hasDivider: Boolean): Int {
		val stops = if (row.enabled) listOf(PaneStop(row.id, x + width / 2)) else emptyList()
		return add(UnitContent.Row(row, style, hasDivider), x, y, width, style.height(row), stops, row.id)
	}

	private fun placeBlock(block: SettingsBlock, x: Int, y: Int, width: Int): Int = when (block) {
		is SettingsRow -> placeRow(block, x, y, width, RowStyle.Wide, hasDivider = false)
		is ThemeBlock -> {
			val stops = listOf(PaneStop(themeKey(false), x + 151), PaneStop(themeKey(true), x + 475))
			add(UnitContent.Block(block), x, y, width, 220, stops, themeKey(block.isLight))
		}

		is AccentBlock -> {
			val stops = CrackflixAccent.entries.mapIndexed { index, accent -> PaneStop(accentKey(accent), x + 28 + index * 70) }
			add(UnitContent.Block(block), x, y, width, 56, stops, accentKey(block.selected))
		}

		is UpdateBlock -> {
			// The buttons sit at the end of the card. Their exact width depends on the language and does not matter here.
			val actions = block.status.actions
			val stops = actions.mapIndexed { index, action ->
				PaneStop(updateKey(actions, action), x + width - 160 - (actions.lastIndex - index) * 240)
			}
			add(UnitContent.Block(block), x, y, width, block.status.height, stops, stops.lastOrNull()?.key)
		}

		is FactsBlock -> add(UnitContent.Block(block), x, y, width, block.facts.size * 40 + 22)
		is SubtitlePreviewBlock -> add(UnitContent.Block(block), x, y, width, PreviewHeight)
		is ChangesBlock -> {
			var bottom = y
			block.changes.forEachIndexed { index, change ->
				if (index > 0) bottom += CardGap
				bottom = add(UnitContent.Change(change), x, bottom, width, 82)
			}
			bottom
		}
	}

	private fun add(
		content: UnitContent,
		x: Int,
		y: Int,
		width: Int,
		height: Int,
		stops: List<PaneStop> = emptyList(),
		home: String? = null,
	): Int {
		elements += PaneUnit(content, x, y, width, height, stops, home.takeIf { stops.isNotEmpty() })
		return y + height
	}

	/** Read-only content takes focus when it would otherwise stay below the edge of the screen for good. */
	private fun letLongTextScroll(elements: List<PaneElement>): List<PaneElement> {
		val result = elements.toMutableList()
		val order = elements.indices.filter { elements[it] is PaneUnit }.sortedBy { elements[it].y }
		val viewport = if (pinned != null) PaneLayout.Viewport - PaneLayout.PinnedHeight else PaneLayout.Viewport
		var visible = viewport
		order.forEach { index ->
			var unit = elements[index] as PaneUnit
			if (unit.stops.isEmpty() && unit.bottom > visible && unit.content !is UnitContent.Row) {
				val key = "$ReadKey$index"
				unit = unit.copy(stops = listOf(PaneStop(key, unit.x + unit.width / 2)), home = key)
				result[index] = unit
			}
			if (unit.stops.isNotEmpty()) visible = maxOf(visible, unit.y - PaneLayout.Pivot + viewport)
		}
		return result
	}

	private companion object {
		const val SectionGap = 44
		const val PanelGap = 22
		const val CardGap = 10
		const val HeaderGap = 64

		/** Where the columns start below a header, so they do not move when the header grows by a line. */
		const val ColumnTop = 284
	}
}

internal val UpdateStatus.height: Int get() = if (this is UpdateStatus.Failed || this is UpdateStatus.Unavailable) 220 else 187

internal const val PreviewHeight = 240

internal const val NoticeKey = "notice"

/** Starts the key of content that takes focus only so it can be read. */
internal const val ReadKey = "read-"

internal fun themeKey(isLight: Boolean) = if (isLight) "theme-light" else "theme-dark"

/** The main button keeps its key while its action changes, so focus stays on the card from download to installation. */
internal fun updateKey(actions: List<UpdateAction>, action: UpdateAction): String =
	if (action == actions.last()) "update" else "update-${action.name}"

internal fun accentKey(accent: CrackflixAccent) = "accent-${accent.name}"
