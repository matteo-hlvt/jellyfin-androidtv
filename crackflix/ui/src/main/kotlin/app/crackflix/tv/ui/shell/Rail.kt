package app.crackflix.tv.ui.shell

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import app.crackflix.tv.ui.R
import app.crackflix.tv.ui.component.RailWidth
import app.crackflix.tv.ui.component.Text
import app.crackflix.tv.ui.focus.CircleRadius
import app.crackflix.tv.ui.focus.FocusGroup
import app.crackflix.tv.ui.focus.FocusLayout
import app.crackflix.tv.ui.focus.Move
import app.crackflix.tv.ui.focus.focusGroup
import app.crackflix.tv.ui.focus.focusItem
import app.crackflix.tv.ui.focus.focusRing
import app.crackflix.tv.ui.focus.pressable
import app.crackflix.tv.ui.focus.rememberFocusTransition
import app.crackflix.tv.ui.icon.CrackflixIcon
import app.crackflix.tv.ui.icon.CrackflixIcons
import app.crackflix.tv.ui.icon.Icon
import app.crackflix.tv.ui.icon.MoonLogo
import app.crackflix.tv.ui.image.Artwork
import app.crackflix.tv.ui.image.LocalArtworkLoader
import app.crackflix.tv.ui.model.Art
import app.crackflix.tv.ui.theme.CrackflixTheme
import app.crackflix.tv.ui.theme.ProfileGradient
import app.crackflix.tv.ui.theme.px
import app.crackflix.tv.ui.theme.rubik

/** Everything the rail can open. */
enum class RailDestination(internal val icon: CrackflixIcon?, @get:StringRes internal val label: Int) {
	Search(CrackflixIcons.Search, R.string.crackflix_nav_search),
	Home(CrackflixIcons.House, R.string.crackflix_nav_home),
	Movies(CrackflixIcons.Film, R.string.crackflix_nav_movies),
	Shows(CrackflixIcons.Tv, R.string.crackflix_nav_shows),
	Seerr(CrackflixIcons.ZoomIn, R.string.crackflix_nav_seerr),
	Calendar(CrackflixIcons.CalendarDays, R.string.crackflix_nav_calendar),
	Favorites(CrackflixIcons.Heart, R.string.crackflix_nav_favorites),
	Settings(CrackflixIcons.Settings, R.string.crackflix_nav_settings),

	/** The avatar, which opens the profile picker. */
	Profile(null, R.string.crackflix_nav_profile),
	;

	internal val isPrimary: Boolean get() = this < Settings
}

/** Who is signed in, as the rail and the profile picker show it. */
@Immutable
data class ProfileBadge(val name: String, val picture: Art? = null) {
	val initial: String get() = name.trim().take(1).uppercase()
}

/** The navigation rail. Icon-only at a fixed width; the selected destination carries a fill and a gradient tick. */
@Composable
internal fun Rail(
	selected: RailDestination?,
	profile: ProfileBadge,
	group: FocusGroup,
	onSelect: (RailDestination) -> Unit,
	modifier: Modifier = Modifier,
	onExit: (Move) -> Boolean,
) {
	val colors = CrackflixTheme.colors
	Box(
		modifier
			.width(RailWidth.px)
			.fillMaxHeight()
			.background(colors.rail)
			.focusGroup(group, FocusLayout.Column, onExit),
	) {
		Box(Modifier.align(Alignment.CenterEnd).width(1.px).fillMaxHeight().background(colors.lift(.06f)))
		MoonLogo(48.px, Modifier.align(Alignment.TopCenter).padding(top = 54.px))
		Column(
			Modifier.align(Alignment.Center).fillMaxWidth(),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(10.px),
		) {
			RailDestination.entries.filter { it.isPrimary }.forEach { RailItem(it, it == selected, group) { onSelect(it) } }
		}
		Column(
			Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = 34.px),
			horizontalAlignment = Alignment.CenterHorizontally,
			verticalArrangement = Arrangement.spacedBy(10.px),
		) {
			RailItem(RailDestination.Settings, selected == RailDestination.Settings, group) { onSelect(RailDestination.Settings) }
			RailAvatar(profile, group) { onSelect(RailDestination.Profile) }
		}
	}
}

@Composable
private fun RailItem(destination: RailDestination, isSelected: Boolean, group: FocusGroup, onPress: () -> Unit) {
	val colors = CrackflixTheme.colors
	val focused by group.isFocused(destination.name)
	val shape = RoundedCornerShape(14.px)
	val description = stringResource(destination.label)
	Box(
		Modifier
			.size(60.px, 52.px)
			.focusItem(group, destination.name)
			.pressable(role = Role.Tab, onPress = onPress)
			.semantics {
				selected = isSelected
				contentDescription = description
			},
		contentAlignment = Alignment.Center,
	) {
		if (isSelected) {
			Box(
				Modifier
					.align(Alignment.CenterStart)
					.offset(x = (-16).px)
					.size(3.px, 24.px)
					.background(CrackflixTheme.appearance.accent.tick, RoundedCornerShape(2.px)),
			)
		}
		Box(
			Modifier
				.fillMaxSize()
				.focusRing(rememberFocusTransition(focused), shape, 14.px, inset = true)
				.background(colors.ink(if (isSelected) .12f else if (focused) .06f else 0f), shape),
			contentAlignment = Alignment.Center,
		) {
			destination.icon?.let { Icon(it, 26.px, tint = colors.ink(if (isSelected || focused) 1f else .44f), strokeWidth = 1.9f) }
		}
	}
}

@Composable
private fun RailAvatar(profile: ProfileBadge, group: FocusGroup, onPress: () -> Unit) {
	val key = RailDestination.Profile.name
	val focused by group.isFocused(key)
	val description = stringResource(RailDestination.Profile.label, profile.name)
	Box(
		Modifier
			.size(42.px)
			.focusItem(group, key)
			.pressable(onPress = onPress)
			.semantics { contentDescription = description }
			.focusRing(rememberFocusTransition(focused), CircleShape, CircleRadius, inset = true),
	) {
		ProfilePicture(profile, Modifier.fillMaxSize(), 15f)
	}
}

/** A round profile picture, or the initial on the brand gradient when there is none. */
@Composable
fun ProfilePicture(profile: ProfileBadge, modifier: Modifier = Modifier, textSize: Float) {
	Box(
		modifier
			.clip(CircleShape)
			.background(ProfileGradient)
			.border(1.5.px, CrackflixTheme.colors.lift(.16f), CircleShape),
		contentAlignment = Alignment.Center,
	) {
		if (profile.picture?.url != null && LocalArtworkLoader.current != null) {
			Artwork(profile.picture, Modifier.fillMaxSize())
		} else {
			Text(profile.initial, rubik(600, textSize), color = Color(0xFFF4F6FB).copy(alpha = .9f))
		}
	}
}
