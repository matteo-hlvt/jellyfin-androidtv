package org.jellyfin.androidtv.integration.dream.composable

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import app.crackflix.tv.ui.component.Clock
import app.crackflix.tv.ui.theme.CrackflixTheme

/**
 * @param onClockMoved gets the corner of the screen the clock takes up, or null while there is none.
 */
@Composable
fun DreamHeader(
	showClock: Boolean,
	onClockMoved: (Rect?) -> Unit,
) = Box(
	modifier = Modifier
		.fillMaxSize(),
) {
	// Clock
	AnimatedVisibility(
		visible = showClock,
		enter = fadeIn(),
		exit = fadeOut(),
		modifier = Modifier
			.align(Alignment.TopEnd)
			.onGloballyPositioned { onClockMoved(it.boundsInParent().takeUnless(Rect::isEmpty)) },
	) {
		// Always the dark look, as the background is dark for every profile
		CrackflixTheme {
			Box { Clock() }
		}
	}
}
