package app.crackflix.tv.ui.detail

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.dropShadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.LayoutDirection
import app.crackflix.tv.ui.component.ButtonSize
import app.crackflix.tv.ui.component.Facts
import app.crackflix.tv.ui.component.IconButton
import app.crackflix.tv.ui.component.LocalPageGroup
import app.crackflix.tv.ui.component.MetaChipSize
import app.crackflix.tv.ui.component.MetaChips
import app.crackflix.tv.ui.component.PrimaryButton
import app.crackflix.tv.ui.component.SecondaryButton
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.nestedIn
import app.crackflix.tv.ui.focus.rememberFocusGroup
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.image.LogoArtwork
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.model.DetailAction
import app.crackflix.tv.ui.model.TitleInfo
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.CrackflixType
import app.crackflix.tv.ui.theme.cssShadow
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Id of the first section of a title page, which holds the actions. */
const val HeroSection = "hero"

/** Height of [HeroSection]: the first row starts right below it. */
const val HeroHeight = 662

/**
 * The top of a movie or Seerr page: poster, title with facts and actions, and a panel at the right.
 *
 * Focus moves along the actions and from the last one into the panel.
 *
 * @param posterOverlay drawn over the poster, for the request state on Seerr pages.
 * @param panel content at the right. Its controls register with the group it receives, whose keys are [panelKeys].
 * @param actionRow draws [actions], for pages that need other controls than an [ActionRow]. It gets their group and its place.
 */
@Composable
fun TitleHero(
	info: TitleInfo,
	actions: List<DetailAction>,
	onAction: (String) -> Unit,
	modifier: Modifier = Modifier,
	posterOverlay: @Composable BoxScope.() -> Unit = {},
	panelKeys: List<String> = emptyList(),
	panel: (@Composable BoxScope.(FocusGroup) -> Unit)? = null,
	actionRow: @Composable (FocusGroup, Modifier) -> Unit = { group, placed -> ActionRow(actions, group, onAction, placed) },
) {
	// The hero has a fixed height. Without a tagline there is room for one more line.
	val overview = rememberReadMore(info.overview, CrackflixType.Body, width = 760, maxLines = if (info.tagline == null) 4 else 3)
	HeroRegions(actions, panelKeys, modifier, overview.group) { actionGroup, panelGroup ->
		HeroPoster(info.poster, info.title, Modifier.padding(start = 164.px, top = 148.px), overlay = posterOverlay)
		Column(Modifier.padding(start = 512.px, top = 148.px).width(800.px)) {
			TitleLogo(info, width = 430, height = 114)
			if (info.facts.isNotEmpty()) Facts(info.facts, CrackflixType.Facts, Modifier.padding(top = 18.px))
			if (info.chips.isNotEmpty()) MetaChips(info.chips, MetaChipSize.Large, Modifier.padding(top = 20.px))
			if (info.tagline != null) {
				Text(
					"“${info.tagline.trim('"', '“', '”')}”",
					rubik(400, 21, 1.5, italic = true),
					Modifier.padding(top = 24.px),
					color = CrackflixTheme.colors.ink(.55f),
				)
			}
			ReadMoreText(overview, info.title, Modifier.padding(top = 20.px), CrackflixTheme.colors.ink(.74f))
			actionRow(actionGroup, Modifier.padding(top = 34.px))
		}
		if (panel != null) Box(Modifier.align(Alignment.TopEnd).padding(end = 80.px, top = 148.px)) { panel(panelGroup) }
	}
}

/**
 * Sets up focus between the actions of a hero and the panel beside them, as the [HeroSection] of the page.
 *
 * @param overview the description above the actions, when it can be opened. Up from the actions leads there.
 */
@Composable
fun HeroRegions(
	actions: List<DetailAction>,
	panelKeys: List<String>,
	modifier: Modifier = Modifier,
	overview: FocusGroup? = null,
	content: @Composable BoxScope.(actionGroup: FocusGroup, panelGroup: FocusGroup) -> Unit,
) {
	val page = LocalPageGroup.current
	val hero = rememberFocusGroup(
		HeroSection,
		listOf(
			"overview".takeIf { overview != null && overview.canFocus }, null,
			"actions".takeIf { actions.any { it.enabled } }, "panel".takeIf { panelKeys.isNotEmpty() },
		),
		// Memory only applies when focus returns to the page. Coming from a row below, focus always lands on the actions.
		homeKey = "actions".takeIf { page.hasFocus },
		initialKey = "actions",
		owner = null,
	)
	val actionKeys = actions.map { action -> action.id.takeIf { action.enabled } }
	val actionGroup = rememberFocusGroup("actions", actionKeys, owner = null).nestedIn(hero, "actions")
	val panelGroup = rememberFocusGroup("panel", panelKeys, owner = null).nestedIn(hero, "panel")
	overview?.nestedIn(hero, "overview")
	val forward = if (LocalLayoutDirection.current == LayoutDirection.Rtl) Move.Left else Move.Right
	Box(
		modifier
			.fillMaxSize()
			.focusItem(page, HeroSection, hero)
			.focusGroup(hero, FocusLayout.Grid(columns = 2)) { it == forward && overview?.hasFocus == true && hero.focus("panel") },
	) { content(actionGroup, panelGroup) }
}

/** Whether a hero with these controls can take focus at all. */
internal fun canFocusHero(actions: List<DetailAction>, panelKeys: List<String> = emptyList()): Boolean =
	actions.any { it.enabled } || panelKeys.isNotEmpty()

/** The buttons below the description. */
@Composable
fun ActionRow(
	actions: List<DetailAction>,
	group: FocusGroup,
	onAction: (String) -> Unit,
	modifier: Modifier = Modifier,
	size: ButtonSize = ButtonSize.Regular,
) {
	Row(
		modifier.focusGroup(group, FocusLayout.Row),
		horizontalArrangement = Arrangement.spacedBy((if (size == ButtonSize.Regular) 12 else 10).px),
		verticalAlignment = Alignment.CenterVertically,
	) {
		actions.forEach { action ->
			val onPress = { onAction(action.id) }
			when (action.style) {
				DetailAction.Style.Primary -> PrimaryButton(
					action.label,
					group,
					action.id,
					icon = action.icon,
					isIconFilled = action.isIconFilled,
					enabled = action.enabled,
					size = size,
					onPress = onPress,
				)

				DetailAction.Style.Secondary -> SecondaryButton(
					action.label,
					group,
					action.id,
					icon = action.icon,
					active = action.active,
					enabled = action.enabled,
					size = size,
					onPress = onPress,
				)

				DetailAction.Style.Icon -> action.icon?.let { icon ->
					IconButton(
						icon,
						action.label,
						group,
						action.id,
						active = action.active,
						enabled = action.enabled,
						size = size.height,
						radius = size.radius,
						iconSize = size.icon,
						onPress = onPress,
					)
				}
			}
		}
	}
}

/** Title artwork, or the title as text at the same height so the lines below stay where they are. */
@Composable
fun TitleLogo(info: TitleInfo, width: Int, height: Int, modifier: Modifier = Modifier) {
	Box(modifier.height(height.px).semantics { heading() }, contentAlignment = Alignment.BottomStart) {
		LogoArtwork(info.logo, Modifier.size(width.px, height.px), Alignment.BottomStart, info.title) {
			Text(info.title, CrackflixType.Display, maxLines = 2)
		}
	}
}

/** The large poster of a detail page. */
@Composable
fun HeroPoster(
	art: Art?,
	title: String,
	modifier: Modifier = Modifier,
	width: Int = 302,
	height: Int = 452,
	overlay: @Composable BoxScope.() -> Unit = {},
) {
	val shape = RoundedCornerShape(16.px)
	val shadow = cssShadow(y = 30, blur = 70, color = Color.Black.copy(alpha = .6f))
	Box(modifier.size(width.px, height.px).dropShadow(shape, shadow).clip(shape)) {
		Artwork(art, Modifier.fillMaxSize(), title = title, titleStyle = rubik(600, 27, 1.22), titleAlpha = 1f)
		overlay()
		Box(Modifier.fillMaxSize().border(1.px, Color.White.copy(alpha = .1f), shape))
	}
}
