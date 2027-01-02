package app.crackflix.tv.ui.search

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusHalo
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.mono
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** One key of the on-screen keyboard. */
internal sealed interface SearchKey {
	/** Key in the focus group. */
	val id: String

	/** Whether the key keeps working while select is held. */
	val repeats: Boolean get() = false

	fun press(editor: QueryEditor)

	data class Character(val character: Char) : SearchKey {
		override val id = character.toString()

		override fun press(editor: QueryEditor) = editor.insert(character.lowercase())
	}

	enum class Command(
		val icon: CrackflixIcon,
		@param:StringRes val label: Int,
		@param:StringRes val description: Int,
		override val repeats: Boolean = false,
		private val action: QueryEditor.() -> Unit,
	) : SearchKey {
		Left(CrackflixIcons.ChevronLeft, R.string.crackflix_search_key_left, R.string.crackflix_search_key_left_description, true, {
			moveCaret(-1)
		}),
		Right(CrackflixIcons.ChevronRight, R.string.crackflix_search_key_right, R.string.crackflix_search_key_right_description, true, {
			moveCaret(1)
		}),
		Space(CrackflixIcons.Space, R.string.crackflix_search_key_space, R.string.crackflix_search_key_space, action = { insert(" ") }),
		Delete(CrackflixIcons.Delete, R.string.crackflix_search_key_delete, R.string.crackflix_search_key_delete, true, { delete() }),
		Clear(CrackflixIcons.Eraser, R.string.crackflix_search_key_clear, R.string.crackflix_search_key_clear_description, action = {
			clear()
		}),
		;

		override val id = name.lowercase()

		override fun press(editor: QueryEditor) = action(editor)
	}

	companion object {
		private val characters = (('A'..'Z') + ('0'..'9')).map(::Character)

		/** The keyboard, row by row. */
		val rows: List<List<SearchKey>> = characters.chunked(Columns) + listOf(Command.entries)

		/** Keys for the focus group. Space covers two columns, of which the second takes no focus. */
		val focusKeys: List<String?> = rows.flatten().flatMap { if (it == Command.Space) listOf(it.id, null) else listOf(it.id) }

		private val byId = rows.flatten().associateBy { it.id }

		fun byId(id: String?): SearchKey? = byId[id]
	}
}

private const val Columns = 6
private const val KeyWidth = 88
private const val KeyGap = 10

/** Width of the whole keyboard and everything above it. */
internal const val KeyGridWidth = Columns * KeyWidth + (Columns - 1) * KeyGap

internal fun keyGridHeight(keyHeight: Int): Int = SearchKey.rows.size * (keyHeight + KeyGap) - KeyGap

/**
 * The on-screen keyboard. Like a real one it reads from left to right in every language, so [onExit] gets the side as it is on
 * screen.
 */
@Composable
internal fun KeyGrid(editor: QueryEditor, group: FocusGroup, keyHeight: Int, modifier: Modifier = Modifier, onExit: (Move) -> Boolean) {
	CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
		Column(
			modifier
				.width(KeyGridWidth.px)
				.focusGroup(group, FocusLayout.Grid(Columns)) { move -> group.moveAcrossSpace(move) || onExit(move) },
			verticalArrangement = Arrangement.spacedBy(KeyGap.px),
		) {
			SearchKey.rows.forEach { row ->
				Row(horizontalArrangement = Arrangement.spacedBy(KeyGap.px)) {
					row.forEach { key ->
						val width = if (key == SearchKey.Command.Space) KeyWidth * 2 + KeyGap else KeyWidth
						KeyCap(key, group, Modifier.size(width.px, keyHeight.px)) { key.press(editor) }
					}
				}
			}
		}
	}
}

/** Moves on from or to the second column of the space bar, which the grid itself treats as a gap. */
private fun FocusGroup.moveAcrossSpace(move: Move): Boolean = when (focusedKey) {
	SearchKey.Command.Space.id -> move == Move.Right && focus(SearchKey.Command.Delete.id)
	SearchKey.Command.Delete.id -> move == Move.Left && focus(SearchKey.Command.Space.id)
	AboveSpaceEnd -> move == Move.Down && focus(SearchKey.Command.Space.id)
	else -> false
}

private const val AboveSpaceEnd = "7"

@Composable
private fun KeyCap(key: SearchKey, group: FocusGroup, modifier: Modifier, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(key.id)
	val shape = RoundedCornerShape(13.px)
	Box(
		modifier
			.focusItem(group, key.id)
			.pressable(onPress = onPress)
			.focusHalo(rememberFocusTransition(focused), shape, 13.px)
			.background(if (focused) colors.solid else colors.lift(.055f), shape)
			.border(1.px, if (focused) colors.solid else colors.lift(.08f), shape),
		contentAlignment = Alignment.Center,
	) {
		when (key) {
			is SearchKey.Character -> Text(key.id, rubik(500, 27), color = if (focused) colors.onSolid else colors.ink(.86f))
			is SearchKey.Command -> CommandLabel(
				key,
				tint = if (focused) colors.onSolid else colors.ink(.78f),
				labelColor = if (focused) colors.onSolid.copy(alpha = .7f) else colors.ink(.5f),
			)
		}
	}
}

@Composable
private fun BoxScope.CommandLabel(key: SearchKey.Command, tint: Color, labelColor: Color) {
	val description = stringResource(key.description)
	Column(
		Modifier.matchParentSize().clearAndSetSemantics { contentDescription = description },
		horizontalAlignment = Alignment.CenterHorizontally,
		verticalArrangement = Arrangement.spacedBy(6.px),
	) {
		Box(Modifier.weight(1.43f), contentAlignment = Alignment.Center) { Icon(key.icon, 23.px, tint = tint) }
		Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
			Text(stringResource(key.label).uppercase(), mono(400, 10, 1, .14), color = labelColor)
		}
	}
}

/** What the remote does while the keyboard has focus. */
@Composable
internal fun KeyLegend(modifier: Modifier = Modifier, isCompact: Boolean = false) {
	Row(modifier.semantics(mergeDescendants = true) {}, horizontalArrangement = Arrangement.spacedBy(26.px)) {
		KeyHint(CrackflixIcons.Move, R.string.crackflix_search_legend_move, isCompact)
		KeyHint(CrackflixIcons.CircleDot, R.string.crackflix_search_legend_type, isCompact)
		KeyHint(CrackflixIcons.ArrowLeft, R.string.crackflix_search_legend_back, isCompact)
	}
}

@Composable
private fun KeyHint(icon: CrackflixIcon, @StringRes label: Int, isCompact: Boolean) {
	val colors = CrackflixTheme.colors
	val shape = RoundedCornerShape(if (isCompact) 8.px else 9.px)
	Row(horizontalArrangement = Arrangement.spacedBy(9.px), verticalAlignment = Alignment.CenterVertically) {
		Box(
			Modifier
				.size(if (isCompact) 28.px else 32.px)
				.background(colors.lift(.06f), shape)
				.border(1.px, colors.lift(.1f), shape),
			contentAlignment = Alignment.Center,
		) { Icon(icon, if (isCompact) 14.px else 15.px, tint = colors.ink(.6f)) }
		Text(stringResource(label).uppercase(), mono(400, 12, 1, .12), color = colors.ink(.36f))
	}
}
